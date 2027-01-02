# Local Kubernetes CD + Cloudflare Tunnel — Audit & Design

> **Trạng thái:** AUDIT + DESIGN + DOCUMENTATION (read-only). Không sửa source, Dockerfile, Compose, manifests, workflow YAML; không cài đặt, không deploy, không chạy migration, không đổi DNS/Tunnel, không commit.

## Quyết định kiến trúc đã chọn (input từ Developer)
**GitHub Actions + Docker + GHCR + Local Kubernetes + Cloudflare Tunnel**

## Mục tiêu
Thiết kế đường đi an toàn: GitHub Push/Release → Build/Test → Security Scan → Docker Build → Push GHCR → Deploy Local Kubernetes → Health Check → Smoke Test, với HTTPS public access qua Cloudflare Tunnel cho demo frontend.

## Phạm vi audit (evidence trực tiếp)
- `deploy/kubernetes/local/*.yaml`, `deploy/kubernetes/README.md`, `deploy/kubernetes/production/README.md`
- `deploy/local/docker-compose.yml`, `deploy/local/.env.example`, `deploy/local/setup-minikube-local.sh`, `deploy/local/postgres/init/10-create-service-roles.sh`, `deploy/local/keycloak/realm-core-banking.json`
- `services/*/Dockerfile`, `services/*/pom.xml`, `services/*/src/main/resources/application.yml`, `services/*/src/main/resources/db/migration/`
- `.github/workflows/ci.yml`, `.github/scripts/workspace-smoke.sh`
- `frontend/package.json`, `frontend/apps/*/.env.example`, `frontend/apps/*/src/auth.ts`, `frontend/packages/auth-utils/src/secure-url.mjs`
- Tài liệu chính thức: Minikube, k3d, kind, GitHub Actions (secure use/self-hosted runners/GHCR), Docker Buildx cache, Kubernetes docs, Trivy, Cloudflare Tunnel/Access, Redgate Flyway docs.

## Ký hiệu
| Ký hiệu | Ý nghĩa |
|---|---|
| **AS-IS** | Có bằng chứng trong repo/environment hiện tại |
| **TO-BE** | Kiến trúc/quy trình đề xuất |
| **GAP** | Thiếu thành phần/kiểm soát cần bổ sung |
| **UNKNOWN / NEED VERIFICATION** | Chưa đủ bằng chứng, cần Developer xác nhận |

## Bộ tài liệu
1. [`kubernetes-current-state-audit.md`](../../reports/archive/KUBERNETES-CURRENT-STATE-AUDIT-AS-IS.md) — AS-IS manifests, Docker/Compose/K8s đối chiếu, GAP.
2. [`local-cluster-comparison.md`](./local-cluster-comparison.md) — Minikube vs K3d vs Kind + khuyến nghị giữ Minikube.
3. [`docker-ghcr-spec.md`](./docker-ghcr-spec.md) — Image lifecycle, naming/tagging/digest, GHCR auth, supply chain.
4. [`cloudflare-tunnel-spec.md`](./cloudflare-tunnel-spec.md) — Model A vs B, hostname routing, Access, OIDC/Auth.js impact.
5. [`cd-pipeline-spec.md`](./cd-pipeline-spec.md) — Tách CI / publish / CD; self-hosted runner vs Argo CD; rollback.
6. [`database-migration-strategy.md`](../database/database-migration-strategy.md) — Flyway audit, ownership, expand/contract, backup/recovery.
7. [`resource-optimization.md`](./resource-optimization.md) — Profile local tiết kiệm RAM/CPU, khởi điểm vs benchmark.
8. [`implementation-roadmap.md`](./implementation-roadmap.md) — 7 phase, prerequisites/files/tasks/acceptance/risks.
9. [`operations-runbook.md`](../runbooks/local-kubernetes.md) — vận hành, rollback app, backup/restore DB thủ công, xử lý sự cố.

## Kiến trúc TO-BE tổng thể
```mermaid
flowchart TD
    Dev[Developer Push / Release Tag] --> GH[GitHub Actions\nCI: build + test + scan]
    GH --> Build[Docker Build\n(JAR từ Maven CI)\nTrivy image scan]
    Build -->|push immutable SHA + digest| GHCR[(GHCR\nprivate packages)]
    GHCR -->|imagePullSecrets ghcr-pull| K8S[Local Kubernetes\nMinikube docker driver]
    K8S --> App[Backend 12 services\n(+ Frontend apps TO-BE)]
    CF[Cloudflare Edge\nHTTPS + Access] -->|Tunnel outbound 7844| CD[cloudflared Deployment\nin cluster]
    CD -->|ClusterIP| Ing[Ingress\nchỉ public hostnames]
    Ing --> App
    DB[(Postgres + Kafka + Keycloak\nDocker Compose volume ngoài cluster)] -.->|ExternalName host.minikube.internal| App
```

## Nguyên tắc bảo mật bắt buộc
- Không public Postgres, Kafka, Redis, Kafka UI, Keycloak Admin Console, actuator endpoints.
- Không lưu Tunnel token/registry token/DB password trong Git/image/logs.
- Không dùng `:latest` hay `:ci` làm deployment identity; dùng `sha-<gitsha>`/digest.
- Không tự động chạy migration destructive; app không dùng quyền DDL mặc định.
- Không auto-deploy Production/Public chưa approval; demo public chỉ các frontend được phép + Access cho Admin/Teller.

## Trạng thái môi trường hiện tại (snapshot read-only)
- Trong shell audit: `minikube`, `k3d`, `kind`, `cloudflared`: **NOT_FOUND**; `kubectl`: `/snap/bin/kubectl`. Điều này **không** khẳng định máy Developer khác; xem `UNKNOWN` trong các tài liệu.
