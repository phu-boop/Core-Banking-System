# Resource Optimization for Resource-Constrained Local Machine

> **Trạng thái:** DESIGN (read-only). Các con số dưới đây là **ĐIỂM KHỞI ĐIỂM (starting point) để benchmark**, **không** phải limits tùy tiện hay giá trị đã xác nhận trên phần cứng của Developer.

## 1) AS-IS evidence & vấn đề chính
- `deploy/kubernetes/local/*.yaml` (12 Deployment): **không có** `resources.requests` hay `resources.limits` nào.
- Hầu hết `services/*/Dockerfile`: `java -XX:MaxRAMPercentage=75.0 -jar app.jar` (`party-service` không có flag này).
- **Vấn đề nghiêm trọng:** `MaxRAMPercentage` tính theo **cgroup memory limit** nếu có; khi **không có memory limit**, JVM đọc **toàn bộ RAM host** → 12 JVM có thể mỗi tiến trình xin ~75% RAM host → **host OOM / thrashing** rất nhanh. Đây là lý do **bắt buộc đặt memory limit (hoặc `-Xmx` rõ ràng)** trước khi chạy đầy đủ 12 service.
- Infra chạy ngoài cluster qua Docker Compose (`deploy/local/docker-compose.yml`): Postgres 17.12, Keycloak 26.1.3, Kafka 3.9.0, Kafka UI, Mailpit — **cùng cạnh tranh RAM/CPU** với Minikube control plane (≥2 CPU, ≥2GB RAM, ≥20GB disk theo docs Minikube; mặc định `--cpus=2`).
- Startup/liveness/readiness probe: startup `periodSeconds: 5`, `failureThreshold: 24` → tối đa **120s** cho JVM khởi động; khi CPU bị throttle, startup có thể vượt ngưỡng này → CrashLoopBackOff.
- **UNKNOWN**: CPU/RAM/disk thực tế của máy Developer; mức tải (idle/demo/load test); số lượng service chạy đồng thời; có Redis hay không (không có evidence trong repo).

## 2) Nguyên tắc thiết lập (theo Kubernetes docs)
- **Requests** dùng cho scheduler & resource reservation tối thiểu; **limits** do kubelet enforcing (memory vượt limit → **OOMKilled**; CPU vượt limit → **throttling**, tăng latency).
- **Memory limit là bắt buộc** cho mọi JVM để `MaxRAMPercentage=75.0` có ý nghĩa an toàn; nên để ~25% còn lại cho non-heap (metaspace, thread stack, direct buffer, JIT, container overhead).
- Với CPU: ưu tiên `requests` hợp lý + `limits` **rộng** (hoặc chỉ request, không CPU limit) cho service giao dịch để giảm throttling; trên máy hạn chế có thể đặt CPU limit vừa phải nhưng **phải đo p99 latency**.
- Phân biệt rõ: **starting point** (bảng dưới) vs **đã benchmark** (chỉ sau khi đo `kubectl top`, JVM metrics, load test). Không copy limits từ production vào local.

## 3) Đề xuất starting point — Profile "Lean local" (máy ~8GB RAM)

| Nhóm service | Số pod | CPU request | Memory request | CPU limit | Memory limit | Ghi chú JVM |
|---|---:|---:|---:|---:|---:|---|
| Core transaction: `account`, `ledger`, `transfer`, `payment`, `identity` | 5 | 150m | 320Mi | 400m | 640Mi | `MaxRAMPercentage=75.0` → ~480Mi heap, ~160Mi non-heap |
| Secondary: `party`, `branch`, `corporate`, `notification`, `audit`, `reporting` | 6 | 100m | 256Mi | 300m | 512Mi | `party-service` cần thêm flag hoặc `-Xmx` |
| `api-docs-service` | 1 | 50m | 128Mi | 200m | 256Mi | Nhẹ |
| **Tổng 12 pod** | **12** | **1.35 CPU** | **3.40Gi** | **4.20 CPU** | **6.45Gi** | Chưa gồm control plane + Compose |

**Thành phần ngoài cluster cần cộng vào budget (cần đo thực tế):**
| Thành phần | Ước tính tham khảo |
|---|---|
| Minikube control plane (Docker driver) | ~1–2Gi RAM, ~0.5–1 CPU |
| Postgres (`postgres-data`) | ~256–512Mi (tùy cache/data) |
| Keycloak | ~800Mi–1.5Gi (JVM nặng nhất trong Compose) |
| Kafka | ~512Mi–1Gi |
| Kafka UI + Mailpit | ~200–400Mi |
| **Tổng worst-case toàn máy** | **~10–12Gi RAM** → **vượt máy 8GB** nếu chạy tất cả cùng lúc |

### Hệ quả & cách xử lý trên máy hạn chế
```mermaid
flowchart LR
    HOST[Máy Developer\nRAM/CPU? UNKNOWN] --> CP[Minikube control plane\n~1-2Gi]
    HOST --> COMP[Compose: Postgres\nKeycloak, Kafka, UI, Mailpit\n~2-3.5Gi]
    HOST --> PODS[12 JVM Pods\nrequests 3.4Gi / limits 6.45Gi]
    CP & COMP & PODS --> BUDGET{Tổng có vượt RAM host?}
    BUDGET -->|Có| OPT[Giảm quy mô:\n• scale-down/stop service không dùng\n• tắt Kafka UI khi không cần\n• giảm Keycloak/Kafka heap\n• nâng RAM host / profile nhẹ hơn]
    BUDGET -->|Không| BENCH[Benchmark & tune\nkubectl top / JVM metrics / load test]
```

**TO-BE bổ sung (Phase 4–7):**
- Frontend (3 Next.js app): starting `requests: 50m/128Mi`, `limits: 250m/384Mi` mỗi app (tổng +~1.1Gi limits).
- `cloudflared`: `requests: 20m/32Mi`, `limits: 100m/128Mi`.
- Quy tắc khi RAM host ≤8GB: chỉ chạy đồng thời subset cần thiết (ví dụ `identity, party, account, ledger, transfer, payment, api-docs` + frontend đang demo); `kubectl scale deployment/<svc> --replicas=0` cho service không dùng thay vì xoá manifest.
- **Không** đặt `requests = limits` cho CPU (dễ throttle); có thể cân nhắc `requests = limits` cho memory nếu muốn QoS Guaranteed cho service lõi sau benchmark (đổi lại là kém elastic).

## 4) Cách benchmark (bắt buộc trước khi chốt số)
1. Đo baseline không tải: `kubectl top nodes`, `kubectl top pods -n core-banking`, `free -h`, `docker stats`.
2. Đo JVM thực tế: `/actuator/metrics/jvm.memory.used`, `jvm.memory.max`, `process.cpu.usage`, GC pause; kiểm tra OOMKilled/`Last State` bằng `kubectl describe pod`.
3. Chạy smoke + load test theo luồng giao dịch (đăng nhập → tạo giao dịch → outbox → Kafka → ledger); theo dõi p95/p99 latency và startup time.
4. Điều chỉnh từng bước: nếu `OOMKilled` → tăng memory limit hoặc giảm `MaxRAMPercentage`; nếu CPU throttling cao → tăng CPU limit/request; nếu startup >120s → tăng `failureThreshold` hoặc CPU request.
5. Ghi kết quả benchmark vào bảng này (trạng thái chuyển từ *starting point* → *validated*) trước khi áp dụng rộng rãi.

## 5) Responsibilities
| Thành phần | Trách nhiệm |
|---|---|
| K8s Deployment manifests | Khai báo `resources.requests/limits` + `MaxRAMPercentage` nhất quán |
| Developer | Cung cấp số liệu phần cứng, chạy benchmark, duyệt profile |
| CI/CD | Không đổi resources tự động; cảnh báo nếu pod OOMKilled |
| Cloudflare/Tunnel | Giới hạn tài nguyên riêng, không share limit với app |

## 6) Risks & Checklist
| Rủi ro | Giảm thiểu |
|---|---|
| Không có memory limit → JVM đọc RAM host → OOM host | Bắt buộc memory limit + `MaxRAMPercentage`/`-Xmx` trước khi chạy full 12 service |
| Limits quá thấp → OOMKilled/ CrashLoop | Starting point rõ ràng + benchmark + startupProbe đủ |
| CPU limit quá thấp → p99 tăng | Ưu tiên CPU request, limit rộng; đo latency |
| Cộng dồnlimits > RAM host | Tính budget toàn máy gồm control plane + Compose; scale-down service không dùng |
| Quên thêm flag cho `party-service` | Đưa vào checklist Dockerfile hardening (Phase 2) |

**Checklist**
- [ ] Developer khai báo CPU/RAM/disk máy local (`UNKNOWN`).
- [ ] Chọn profile starting point và chạy benchmark trước khi chốt limits.
- [ ] Kiểm tra `kubectl describe pod` không có `OOMKilled` sau 30 phút chạy tải demo.
- [ ] Ghi lại số liệu `kubectl top` vào tài liệu hoặc artifact benchmark.

**Acceptance Criteria**
- [ ] 100% workload trong `deploy/kubernetes/local/` có `resources.requests` và `memory.limits` rõ ràng.
- [ ] `party-service` có `MaxRAMPercentage`/`-Xmx` tương đương các service khác.
- [ ] Tổng memory requests + control plane + Compose ≤ RAM host đo được (có headroom ≥15–20%).
- [ ] Không có pod nào bị OOMKilled trong kịch bản demo đã duyệt; startup hoàn tất trước `startupProbe.failureThreshold`.
