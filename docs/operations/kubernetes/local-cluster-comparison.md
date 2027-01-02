# Local Kubernetes Cluster Comparison — Minikube vs K3d vs Kind

> **Trạng thái:** DESIGN (read-only). Không cài đặt, không khởi tạo cluster, không đổi manifest hiện có.
> **Kết luận ngắn:** **Giữ Minikube** làm nền tảng local hiện tại; **không tự động chuyển sang K3d**. Chỉ cân nhắc K3d nếu Developer duyệt và chấp nhận rework hạ tầng.

## 1) AS-IS evidence
- `deploy/local/setup-minikube-local.sh:30-32`: `minikube start` (mặc định Docker driver trên Linux), sau đó `minikube image load core-banking/<svc>:ci` và `kubectl apply -k deploy/kubernetes/local`.
- `deploy/kubernetes/local/external-infrastructure.yaml`: 3 `ExternalName` trỏ tới `host.minikube.internal` (postgres:5432, keycloak:8180, kafka:9094) — **đặc thù Minikube Docker driver trên Linux**.
- `deploy/kubernetes/README.md`: hướng dẫn prerequisite dùng Minikube.
- Trong shell audit: `minikube`, `k3d`, `kind` đều **NOT_FOUND**; `kubectl` có tại `/snap/bin/kubectl`. Đây chỉ là snapshot của môi trường audit, không khẳng định máy Developer (`UNKNOWN`).

## 2) Tiêu chí & dữ liệu từ tài liệu chính thức

| Tiêu chí | **Minikube** (Docker driver) | **K3d** (K3s trong Docker) | **Kind** (node là Docker container) |
|---|---|---|---|
| Kiến trúc | Single-node VM/container, full K8s control plane | Lightweight K3s chạy trong Docker, hỗ trợ multi-node | Multi-node K8s bằng container, dùng kubeadm |
| Yêu cầu tối thiểu | **≥2 CPUs, ≥2GB RAM, ≥20GB disk**; mặc định `--cpus=2`, `--disk-size=20000mb` | Docker **≥20.10.5**; tài nguyên phụ thuộc số node (nhẹ hơn control plane Minikube) | Docker; tài nguyên phụ thuộc số node |
| Tích hợp Docker host | Có `host.minikube.internal` (Linux Docker driver) → **khớp AS-IS** | Có `host.k3d.internal`, nhưng **không tự thay thế** `host.minikube.internal` | Không có `host.minikube.internal`; cần `extraPortMappings` / host gateway cấu hình riêng |
| Nạp image local | `minikube image load <image>` (đã dùng trong script) | `k3d image import <image> -c <cluster>` | `kind load docker-image <image> --name <cluster>` |
| Registry local / GHCR pull | Có registry addon; pull GHCR cần `imagePullSecrets`; có thể cấu hình insecure registry | `registries.yaml` khai báo mirror/insecure registry khi tạo cluster | `containerdConfigPatches` cho mirror/insecure registry |
| Ingress | `minikube addons enable ingress` (NGINX); `minikube tunnel` cho LoadBalancer | **Traefik có sẵn**; expose qua `-p 8081:80@loadbalancer` | Cần `cloud-provider-kind v0.9.0+` (hoặc NGINX manual) + `extraPortMappings` 80/443 |
| Storage | `storage-provisioner` + `default-storageclass` (hostPath) | `local-path` provisioner mặc định | `standard` (hostPath) mặc định |
| Networking / public demo | Dễ kết hợp Cloudflare Tunnel (outbound-only, không cần mở port host) | Dễ expose port host; cần Map `host.k3d.internal` hoặc migrate infra | Cần port mapping rõ ràng; ít phù hợp với `ExternalName` AS-IS |
| Developer experience | Đơn giản nhất cho 1 máy, lệnh quen thuộc, tài liệu phong phú | Nhanh, nhẹ, hợp multi-node/CI | Hợp kiểm thử K8s nâng cao, multi-node |
| GHA integration (self-hosted runner) | Runner trên host gọi `minikube image load` / `kubectl apply -k` | Runner gọi `k3d image import` / `kubectl apply -k` | Runner gọi `kind load docker-image` / `kubectl apply -k` |
| Tương thích AS-IS | **Cao nhất** (không đổi `external-infrastructure.yaml`, script, hướng dẫn) | **Trung bình**: phải đổi ExternalName host, lệnh load image, Ingress | **Thấp**: phải đổi ExternalName host, lệnh load image, Ingress/port mapping |

*Nguồn: tài liệu chính thức Minikube (`minikube.sigs.k8s.io/docs/start/`, `/docs/commands/`, `/docs/handbook/ingress/`, `/docs/handbook/images/`), k3d (`k3d.io/v5.8.3/usage/`, `/docs/`), kind (`kind.sigs.k8s.io/docs/user/quick-start/`, `cloud-provider-kind`), tra cứu trong phase research.*

## 3) Phân tích quyết định

```mermaid
flowchart TD
    A[Mục tiêu: chạy 12 backend + frontend local\nvà public qua Cloudflare Tunnel] --> B{Đã có Minikube\ntrên máy Developer?}
    B -->|Có / đồng ý giữ| C[GIỮ MINIKUBE\nKhuyến nghị]
    B -->|Không / muốn nhẹ hơn| D{Cần multi-node\nhoặc Traefik sẵn?}
    D -->|Không| C
    D -->|Có| E[Cân nhắc K3d\nCHỈ khi Developer duyệt]
    C --> F[Tái sử dụng external-infrastructure.yaml\nhost.minikube.internal + setup-minikube-local.sh]
    E --> G[Phải rework: ExternalName → host.k3d.internal\nk3d image import / registries.yaml\nIngress + port mapping]
```

### Vì sao khuyến nghị giữ Minikube
1. **Tái sử dụng tối đa AS-IS**: `deploy/kubernetes/local/` và `setup-minikube-local.sh` đã thiết kế quanh `host.minikube.internal` và `minikube image load`; đổi cluster kéo theo đổi hạ tầng, script, tài liệu và rủi roRegression.
2. **Phù hợp mô hình Cloudflare Tunnel TO-BE**: tunnel chạy outbound-only từ trong cluster → không cần mở port host, không phụ thuộc `minikube tunnel` cho public traffic.
3. **Đủ cho quy mô hiện tại**: 12 JVM backend + 3 frontend + infra Compose nằm ngoài cluster; yêu cầu ≥2 CPU/≥2GB RAM là ngưỡng tối thiểu, thực tế cần benchmark (xem [`resource-optimization.md`](./resource-optimization.md)).
4. **Chi phí chuyển đổi không mang lại lợi ích trực tiếp** ở giai đoạn audit/design này; tránh "migration do cluster" khi chưa có nhu cầu multi-node.

### Khi nào nên cân nhắc K3d (không tự động thực hiện)
- Máy Developer bị giới hạn RAM/CPU và đo được Minikube control plane chiếm quá nhiều tài nguyên.
- Cần multi-node để luyện tập scheduling/NetworkPolicy/rolling update thực tế.
- Muốn dùng Traefik có sẵn và `registries.yaml` thay vì quản lý `imagePullSecrets` thủ công.
- **Điều kiện tiên quyết nếu đổi**: duyệt lại `external-infrastructure.yaml`, `runtime-config.yaml`, script setup, chiến lược nạp image, và chạy lại toàn bộ acceptance criteria của Phase 1 & 4.

## 4) Responsibilities (TO-BE)
| Thành phần | Trách nhiệm |
|---|---|
| Developer workstation | Chạy Docker (Compose infra), Minikube, self-hosted GHA runner |
| Minikube (Docker driver) | Chạy 12+ workload K8s, `imagePullSecrets`, Ingress (tùy chọn) |
| Docker Compose | Postgres (volume `postgres-data`), Keycloak, Kafka, Kafka UI, Mailpit |
| GitHub-hosted runner | CI + build/push GHCR |
| Self-hosted runner | `kubectl` deploy vào Minikube context |

## 5) Security & rủi ro
- `host.minikube.internal` cho phép pod truy cập **mọi cổng đã publish trên host**, không chỉ Postgres/Keycloak/Kafka → cần NetworkPolicy + chỉ publish cổng cần thiết (hiện Compose publish Kafka UI, Mailpit).
- Minikube Docker driver dùng privileged container cho node; chạy trên máy Developer cá nhân, **không** dùng cho môi trường chia sẻ/production.
- Không dùng `minikube dashboard` public; không expose Kubernetes API qua Tunnel.
- Rủi ro nếu chuyển K3d mà quên đổi ExternalName: pod `CreateContainerConfigError`/DNS fail hoặc (tệ hơn) trỏ nhầm dịch vụ khác.

## 6) Checklist & Acceptance Criteria
**Checklist trước khi quyết định**
- [ ] Developer xác nhận OS, CPU/RAM/disk thực tế và trạng thái Minikube (`UNKNOWN`).
- [ ] Xác nhận giữ Minikube hay duyệt chuyển K3d (mặc định: giữ).
- [ ] Nếu giữ: kiểm chứng `host.minikube.internal` phân giải và kết nối tới Postgres/Keycloak/Kafka.

**Acceptance Criteria (nếu giữ Minikube)**
- [ ] `minikube start` thành công với cấu hình CPU/RAM được benchmark và ghi lại.
- [ ] `kubectl apply -k deploy/kubernetes/local` không lỗi thiếu Secret (đã bổ sung 3 secret thiếu).
- [ ] `minikube image load` hoặc GHCR pull nạp được image immutable cho từng workload.
- [ ] Cloudflare Tunnel trong cluster kết nối tới frontend Service mà không mở NodePort/public host port.

**UNKNOWN / NEED VERIFICATION**
- Tài nguyên phần cứng thực tế của máy Developer; phiên bản Minikube/Docker đã cài; có từng chạy `setup-minikube-local.sh` thành công chưa.
