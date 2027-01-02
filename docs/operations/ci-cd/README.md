# CI/CD cho Core-Banking-System (Audit + Thiết kế)

> **Trạng thái tài liệu:** AUDIT + DESIGN + DOCUMENTATION (read-only đối với source code/infra).  
> **Không có workflow YAML/triển khai CI/CD thực thi nào được tạo trong phase này.**

## Mục tiêu
Tài liệu này tổng hợp hiện trạng CI/CD của repository `Core-Banking-System`, các khoảng trống (GAP), và đề xuất kiến trúc CI/CD phù hợp cho hệ thống core banking Java Spring Boot microservices + Next.js frontend. Bộ tài liệu được thiết kế để Developer/AI Agent khác có thể triển khai ở phase tiếp theo sau khi được review/approval.

## Phạm vi đã audit (bằng chứng)
- Repo hiện tại (branch `modernize/java-20261222124829`, working tree có file local untracked `.worktrees/`; không dùng làm bằng chứng tính năng hệ thống).
- CI hiện có: `.github/workflows/ci.yml`, `.github/scripts/workspace-smoke.sh`.
- Backend: root `pom.xml` (Maven reactor), 14 service modules + `platform-error-contract` + `tools/identity-provisioner-cli`, Dockerfile ở 13 service.
- Frontend: `frontend/` npm workspaces (`apps/*`, `packages/*`), 3 Next.js apps.
- Hạ tầng local: `deploy/local/docker-compose.yml`, `deploy/local/.env.example`, `deploy/local/postgres/init/*`, `deploy/local/keycloak/*`, `deploy/local/setup-minikube-local.sh`.
- Kubernetes: `deploy/kubernetes/local/*`, `deploy/kubernetes/README.md`, `deploy/kubernetes/production/README.md` (chỉ gate/chưa có overlay production).
- Kiến trúc/ngữ cảnh (historical analysis): `docs/reports/archive/SOURCE_CODE_ANALYSIS-2026-12-23.md`, service `application.yml`, README liên quan.

## Tổng quan kiến trúc (AS-IS)
- **Backend:** Java 21, Spring Boot 3.5.16 (theo `services/*/pom.xml`), Maven multi-module reactor (`pom.xml`), PostgreSQL/Flyway/JDBC, Kafka, OAuth2/Keycloak, Spring Boot Actuator.
- **Frontend:** Next.js 16.4.6, React 19.3.0, TypeScript 5, `next-auth` beta, npm workspaces (`frontend/package.json`), Node test runner (`node --test`).
- **Local infra:** Docker Compose có PostgreSQL 17.12, Keycloak 26.1.3, Kafka 3.9.0, Kafka UI, Mailpit (`deploy/local/docker-compose.yml`).
- **K8s local:** manifests cho 12 service + config + external infra shim; image tag local `core-banking/<service>:ci`; secrets tạo thủ công/script (`deploy/kubernetes/local/*`, `deploy/kubernetes/README.md`).
- **CI hiện có:** GitHub Actions chỉ cho backend/Maven + Docker build local image + smoke test `api-docs-service` (`.github/workflows/ci.yml`).

## Bộ tài liệu
- [`current-state-audit.md`](../../reports/archive/CI-CD-CURRENT-STATE-AUDIT.md) — AS-IS audit + evidence + GAP.
- [`ci-cd-architecture.md`](./ci-cd-architecture.md) — TO-BE kiến trúc, lựa chọn công cụ, Mermaid diagrams.
- [`ci-pipeline-spec.md`](./ci-pipeline-spec.md) — đặc tả CI backend/frontend/microservices/quality gates.
- [`cd-pipeline-spec.md`](./cd-pipeline-spec.md) — đặc tả CD (image, env, deploy, rollback, DB migration).
- [`security-spec.md`](./security-spec.md) — bảo mật pipeline/supply chain/secrets/banking controls.
- [`implementation-roadmap.md`](./implementation-roadmap.md) — roadmap triển khai theo phase + checklist + acceptance criteria.

## Nguyên tắc thiết kế (áp dụng cho đề xuất TO-BE)
- Phân biệt rõ **AS-IS / TO-BE / GAP / UNKNOWN**.
- Không giả định production/K8s/registry đã sẵn sàng nếu chưa có bằng chứng.
- Ưu tiên giải pháp dễ bảo trì, chi phí thấp, phù hợp quy mô repo hiện tại.
- Banking safety: không tự động deploy prod, không chạy migration destructive tự động, không dùng dữ liệu khách hàng thật trong CI, không bỏ qua security checks.
