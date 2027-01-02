# Implementation Roadmap — 7 Phases (AUDIT → APPROVAL → IMPLEMENT)

> **Trạng thái:** DESIGN (read-only). **Dừng chờ Developer review/approval.** Không có file source, Dockerfile, Compose, manifest, workflow nào được sửa; không cài đặt/deploy/migration/DNS change/commit.
> Mọi đường dẫn "Files cần đổi" bên dưới là **đề xuất tương lai**, chưa tồn tại thay đổi.

## 1) Trình tự & Gate

```mermaid
flowchart TD
    D[Developer review & approve\nquyết định mục 2] --> P1
    P1[Phase 1: Kubernetes readiness] --> G1{Gate 1\ncluster + secrets + infra OK}
    G1 --> P2[Phase 2: Docker image standardization]
    P2 --> P3[Phase 3: GHCR integration]
    G2[Gate 2\npush + pull digest OK] --> P4[Phase 4: Local K8s deployment]
    P3 --> G2
    P4 --> G3{Gate 3\n12 svc + frontend chạy ổn}
    G3 --> P5[Phase 5: Cloudflare Tunnel]
    G3 --> P6[Phase 6: Automated CD]
    P5 --> G4{Gate 4\nHTTPS + Access OK}
    P6 --> G4
    G4 --> P7[Phase 7: Monitoring / rollback / hardening]
```

**Thứ tự khuyến nghị:** 1 → 2 → 3 → 4 → (5 và 6 có thể song song sau Gate 3) → 7. Phase 5 không nên làm trước khi frontend có manifest & OIDC/Access decision; Phase 6 không nên làm trước khi GHCR pull ổn định.

## 2) Quyết định cần Developer xác nhận (bắt buộc trước implementation)
| # | Quyết định | Mặc định đề xuất | Tác động nếu chọn khác |
|---|---|---|---|
| D1 | Giữ **Minikube** hay chuyển K3d? | Giữ Minikube | Đổi K3d → rework `external-infrastructure.yaml`, image load, Ingress |
| D2 | OS / CPU / RAM / disk máy local; đã cài Minikube chưa? | Cần khai báo | Quyết định profile resource & có thể chạy full 12 service không |
| D3 | Có deploy `identity-provisioner` lên K8s không? | Chưa deploy (giữ local dev) | Nếu có → thêm Dockerfile + manifest + CI job |
| D4 | 3 frontend có container hóa & deploy K8s không? | Có (để dùng Tunnel) | Nếu không → Tunnel không có frontend để public, cần nền tảng khác |
| D5 | GHCR owner/visibility (private/public), PAT pull policy | Private + PAT `read:packages` | Public vẫn giữ `imagePullSecrets` để tránh rate-limit |
| D6 | Cloudflare account/zone/domain, Model A hay **B**, hostname cuối | Model B (in-cluster) + placeholder | Model A → mở host port/NodePort, đổi hardening |
| D7 | Access + OIDC model (a) Access gate + Auth.js OIDC qua `auth.example.com`, hay (b) Access làm IdP chính; bật `api.example.com`? | (a), **không** public API | Đổi code/redirectUris/KC_HOSTNAME; ảnh hưởng login flow |
| D8 | Chọn **self-hosted runner** (Phase 6) hay Argo CD ngay? | Self-hosted runner, chưa Argo CD | Argo CD → thêm controller tốn RAM + GitOps write policy |
| D9 | Migration ownership/approval, RPO/RTO, vị trí backup, `identity-service` Maven plugin vs Spring Flyway | Approval tay + backup `pg_dump`, giữ plugin until unified | Đổi Job migration & runbook |
| D10 | Kafka `9094` mismatch & Keycloak `KC_HOSTNAME=localhost` đã vận hành thực tế thế nào? Redis có tồn tại không? | Cần xác minh | Nếu lệch → sửa Compose/runtime-config ở Phase 1 |

## 3) Chi tiết 7 Phase

### Phase 1 — Kubernetes readiness
- **Prerequisites:** D1, D2, D10; có Docker + Minikube (chưa cài ở shell audit).
- **Files cần đổi (tương lai):** `deploy/kubernetes/local/runtime-config.yaml`, `external-infrastructure.yaml`, 12 Deployment (namespace, resources), `deploy/kubernetes/local/kustomization.yaml`, `deploy/local/setup-minikube-local.sh`, `deploy/local/docker-compose.yml` (nếu xác nhận lệch Kafka/Keycloak).
- **Tasks:**
  1. Xác minh kết nối `host.minikube.internal` tới Postgres/Keycloak/Kafka; xử lý Kafka `9094` vs `localhost:9092` và `KC_HOSTNAME=localhost` vs `keycloak:8180`.
  2. Tạo đủ 16 Secret được tham chiếu (bổ sung 3 secret thiếu), đồng nhất namespace (đề xuất `core-banking`) trong manifests + script.
  3. Thêm `resources.requests/limits` starting point + `NetworkPolicy` tối thiểu + ServiceAccount/RBAC tách biệt.
  4. Chạy `kubectl apply -k` dry-run / smoke nội bộ.
- **Acceptance Criteria:** `kubectl get deployments,pods` All Ready; không `CreateContainerConfigError`; không `OOMKilled`; service-to-service & Kafka/Keycloak kết nối đúng.
- **Risks:** Đổi namespace làm lệch secret cũ; chỉnh Kafka/Keycloak có thể ảnh hưởng local dev đang chạy → backup/đánh dấu rollback.

### Phase 2 — Docker image standardization
- **Prerequisites:** Gate 1; D3, D4.
- **Files cần đổi:** 13 `services/*/Dockerfile` (pin digest, `.dockerignore`, `EXPOSE`, `MaxRAMPercentage` cho `party-service`, OCI labels), **mới** Dockerfile cho 3 frontend (nếu D4=Có) và `identity-provisioner` (nếu D3=Có), `.github/workflows/ci.yml` (bổ sung coverage frontend/audit/reporting).
- **Tasks:** Giữ mô hình prebuilt JAR (Phương án A); hardening Dockerfile; thêm `.dockerignore`; định nghĩa build-time vs runtime env cho Next.js.
- **Acceptance Criteria:** `docker build` thành công cho mọi service; không có secret/base image mutable; image chạy non-root đúng port.
- **Risks:** Pin digest cần update định kỳ; Next.js `NEXT_PUBLIC_*` inline lúc build có thể lệch hostname.

### Phase 3 — GHCR integration
- **Prerequisites:** Gate 1/Phase 2; D5.
- **Files cần đổi:** **mới** `.github/workflows/publish.yml` (hoặc job riêng), K8s `imagePullSecrets: [ghcr-pull]`, `deploy/kubernetes/local/*.yaml` (image ref → `ghcr.io/<owner>/<svc>:sha-<sha>` / `@sha256:`), GitHub Secrets `GHCR_PULL_TOKEN`.
- **Tasks:** Buildx + Trivy image scan + SBOM → push GHCR → phát hành `image-digests.json`; tạo `ghcr-pull` Secret từ token; xác minh pull sau khi xoá image local.
- **Acceptance Criteria:** Mọi image có tag SHA + digest; Trivy block HIGH/CRITICAL; pod pull thành công `@sha256:`; không `:latest`/`:ci` trong manifest deploy.
- **Risks:** Token lộ/expired; org policy immutable tag hoặc retention chưa biết → xác nhận trước.

### Phase 4 — Local Kubernetes deployment
- **Prerequisites:** Gate 2 (GHCR pull OK); profile resource đã benchmark sơ bộ; migration plan approved (D9) nếu có schema mới.
- **Files cần đổi:** manifests 12 backend + 3 frontend (nếu D4), `runtime-config.yaml` (URL/đổi HTTP→HTTPS khi cần), Service/Ingress (tùy chọn), `deployments-state.json` (trạng thái digest).
- **Tasks:** Deploy digest refs; chạy migration Job tường minh (nếu có script mới); rollout status + health/readiness + smoke từng service; ghi digest đã deploy.
- **Acceptance Criteria:** 12 backend (+ frontend nếu duyệt) Ready; smoke API/docs/frontend OK; app dùng `<svc>_service_app`, Flyway tắt ở runtime; rollback về digest trước đó được thử thành công.
- **Risks:** Tài nguyên host quá tải → scale-down subset; `LOCAL_DEV_ALLOW_HTTP=true` không phù hợp khi public → rà soát trước Phase 5.

### Phase 5 — Cloudflare Tunnel
- **Prerequisites:** Gate 3; D6, D7; frontend đã chạy trong cluster; Keycloak/Auth.js quyết định rõ.
- **Files cần đổi:** **mới** `deploy/kubernetes/local/cloudflared.yaml` (Deployment + Secret ref), NetworkPolicy chỉ allow `cloudflared → frontend`, frontend ConfigMap/Secret (`AUTH_URL`, `AUTH_KEYCLOAK_ISSUER`, `AUTH_SECRET`), Keycloak realm config (ngoài Git hoặc file baseline được duyệt), GitHub Secret `CLOUDFLARE_TUNNEL_TOKEN`.
- **Tasks:** Tạo Tunnel & hostname trên dashboard (Developer), cấu hình Access cho Admin/Teller, triển khai `cloudflared` Model B, cập nhật redirectUris/webOrigins/post-logout, smoke HTTPS & login/logout từng portal.
- **Acceptance Criteria:** 3 hostname public phản hồi đúng app; Admin/Teller bị chặn bởi Access; không lộ backend/actuator/Kafka UI/Postgres/Keycloak Admin; login OIDC không redirect loop; không token trong Git/image/logs.
- **Risks:** Redirect loop/issuer mismatch; firewall chặn 7844; nhầm wildcard route.

### Phase 6 — Automated CD
- **Prerequisites:** Gate 3/Gate 4; D8; self-hosted runner hardening.
- **Files cần đổi:** **mới** `.github/workflows/cd-deploy.yml`, runner setup/docs, Environment `local-minikube` (reviewers + secrets), RBAC cho CD ServiceAccount, `concurrency` group.
- **Tasks:** Tách 3 stage CI/Publish/CD; CD trigger `workflow_dispatch` hoặc sau publish; deploy digest, rollout status, smoke, audit trail; không chạy fork PR trên runner.
- **Acceptance Criteria:** Deploy tự động (có approval) từ GHCR digest; rollback bằng digest trước đó < 5 phút; audit trail đầy đủ; runner không có cluster-admin; không mở inbound port.
- **Risks:** Runner compromised → RBAC tối thiểu + ephemeral; secret lộ → mask/rotate; deploy đồng thời → concurrency lock.

### Phase 7 — Monitoring, rollback & hardening
- **Prerequisites:** Gate 4; benchmark tài nguyên ( [`resource-optimization.md`](./resource-optimization.md) ); backup/restore drill ( [`database-migration-strategy.md`](../database/database-migration-strategy.md) ).
- **Files cần đổi:** manifests (probes tuning, PodDisruptionBudget nếu multi-replica, NetworkPolicy siết), docs runbook, tùy chọn Prometheus/Grafana hoặc `kubectl top` + alert, cosign/signing, Dependabot cho base image.
- **Tasks:** Dashboard CPU/RAM/JVM/DB; alert OOMKilled/CrashLoop/failed migration; restore drill; rotate token; review `LOCAL_DEV_ALLOW_HTTP` & Access policy; đánh giá có cần Argo CD không.
- **Acceptance Criteria:** Có runbook incident + rollback (app & DB); restore backup thành công; không cảnh báo OOMKilled khi chạy tải demo; mọi secret có chủ sở hữu & lịch rotate.

## 4) Tổng hợp rủi ro xuyên suốt
| Rủi ro | Phase | Giảm thiểu |
|---|---|---|
| Chuyển cluster làm hỏng ExternalName/infra | 1 | Giữ Minikube (D1=Giữ); nếu đổi K3d → rework có checklist riêng |
| Host OOM do JVM không có memory limit | 1, 4 | Memory limit bắt buộc + starting point + benchmark |
| Secret thiếu / lộ | 1, 3, 5, 6 | Bổ sung 3 secret; mọi secret từ GitHub/K8s Secret, không Git/image/log |
| OIDC/Auth.js lệch khi public HTTPS | 4, 5 | Quyết định D7 trước; đồng bộ `AUTH_URL`, `AUTH_KEYCLOAK_ISSUER`, `KC_HOSTNAME`, redirectUris |
| Auto migration không an toàn | 4, 6 | Flyway tắt ở runtime; Job tường minh + approval + backup + expand/contract |
| Self-hosted runner là điểm tin cậy cao | 6 | Không fork PR, RBAC namespace-scoped, ephemeral, Environment protection |
| Không có bằng chứng Redis / Kafka 9094 | 1 | Xác minh D10; không giả định tồn tại |

## 5) Master acceptance checklist (trước khi báo "xong")
- [ ] Developer đã duyệt D1–D10 và phê duyệt từng Phase Gate.
- [ ] 12 backend deploy được bằng image `@sha256:` từ GHCR, không dùng `:latest`/`:ci`.
- [ ] 3 frontend (nếu D4=Có) deploy được và truy cập HTTPS qua Cloudflare Tunnel.
- [ ] Admin/Teller có Cloudflare Access; không lộ infra/actuator.
- [ ] CI / Publish / CD tách biệt, có approval, có audit trail & rollback.
- [ ] Runtime không tự Flyway migrate; migration có backup/approval/expand-contract.
- [ ] Tài nguyên có requests/limits đã benchmark, không OOMKilled.
- [ ] Không có secret/token nào trong Git, Dockerfile, image hay log.

## 6) Tài liệu liên quan
- [`README.md`](./README.md) · [`kubernetes-current-state-audit.md`](../../reports/archive/KUBERNETES-CURRENT-STATE-AUDIT-AS-IS.md) · [`local-cluster-comparison.md`](./local-cluster-comparison.md) · [`docker-ghcr-spec.md`](./docker-ghcr-spec.md) · [`cloudflare-tunnel-spec.md`](./cloudflare-tunnel-spec.md) · [`cd-pipeline-spec.md`](./cd-pipeline-spec.md) · [`database-migration-strategy.md`](../database/database-migration-strategy.md) · [`resource-optimization.md`](./resource-optimization.md)
- Bộ CI/CD tổng quát: [`../README.md`](../ci-cd/README.md), [`../implementation-roadmap.md`](../ci-cd/implementation-roadmap.md)
