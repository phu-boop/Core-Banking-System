# Current State Audit (AS-IS) — CI/CD

## 1) Phạm vi & phương pháp
- **Phạm vi**: audit read-only repo hiện tại (source, CI, Docker, K8s, env/config, test/build scripts).
- **Phương pháp**: đối chiếu trực tiếp file trong repo; không chạy pipeline mới, không sửa file.
- **Ký hiệu**: `AS-IS` (hiện trạng), `GAP` (thiếu), `UNKNOWN/NEED VERIFICATION` (chưa đủ bằng chứng).

## 2) Snapshot repo (evidence)
- Branch hiện tại: `modernize/java-20261222124829` (`git branch --show-current`).
- Working tree có file untracked local: `.worktrees/` (`git status --short`); không phải bằng chứng thành phần hệ thống.
- Không có `.github/CODEOWNERS`, `.github/dependabot.yml|yaml`, `SECURITY.md`.
- Có workflow CI: `.github/workflows/ci.yml`. Có script smoke: `.github/scripts/workspace-smoke.sh`.
- Không có workflow frontend/CD/release/deploy.

## 3) Backend (AS-IS)

### 3.1 Cấu trúc build
- **Maven multi-module reactor** tại root `pom.xml` (packaging `pom`).
- Modules: `platform-error-contract`, 13 services (`service-template`, `identity-service`, `identity-provisioner`, `party-service`, `branch-service`, `corporate-service`, `account-service`, `ledger-service`, `transfer-service`, `payment-service`, `audit-service`, `api-docs-service`, `notification-service`, `reporting-service`), `tools/identity-provisioner-cli`.
- Maven wrapper có sẵn: `mvnw`, `mvnw.cmd`.

### 3.2 Chuẩn kỹ thuật chung (evidence từ pom)
- Java: `<java.version>21</java.version>` ở các service poms.
- Spring Boot parent: `3.5.16` (`spring-boot-starter-parent` trong service poms).
- Test stack phổ biến: `spring-boot-starter-test`, `testcontainers` (PostgreSQL/JUnit Jupiter) ở nhiều service.
- Flyway: dependency `flyway-core` + `flyway-database-postgresql` ở các service có DB; plugin Maven Flyway chỉ cấu hình rõ ở `services/identity-service/pom.xml`.
- Packaging: `spring-boot-maven-plugin`; surefire có cấu hình ở nhiều service.

### 3.3 Ma trận service backend (tóm tắt)
| Service | Dockerfile | K8s local manifest | DB/Flyway migration dir | Ghi chú (AS-IS) |
|---|:---:|:---:|:---:|---|
| platform-error-contract | N/A (library) | N/A | N/A | Shared contract, được install trong CI job riêng lẻ |
| identity-service | Có | Có | Có (18 SQL) | Có Flyway Maven plugin; app config `spring.flyway.enabled=false` |
| identity-provisioner | **Không** | **Không** | **Không** | Có trong reactor; có integration tests/Testcontainers; có Kafka producer/OTP flow |
| party-service | Có | Có | Có (1) | `spring.flyway.enabled=false` |
| branch-service | Có | Có | Có (1) | `spring.flyway.enabled=false` |
| corporate-service | Có | Có | Có (5) | `spring.flyway.enabled=false` |
| account-service | Có | Có | Có (2) | Flyway schema config có; app không tắt rõ `enabled=false` |
| ledger-service | Có | Có | Có (2) | Flyway schema config có |
| transfer-service | Có | Có | Có (6) | `spring.flyway.enabled=false`; có Kafka/outbox |
| payment-service | Có | Có | Có (2) | `spring.flyway.enabled=true` |
| audit-service | Có | Có | Có (2) | `spring.flyway.enabled=true` |
| notification-service | Có | Có | Có (7) | Kafka consumer + email/OTP + Flyway enabled |
| reporting-service | Có | Có | Có (2) | `spring.flyway.enabled=true` |
| api-docs-service | Có | Có | Không | aggregator OpenAPI/proxy; smoke test CI có |
| service-template | Có | Không (template) | Không | Template, không phải workload triển khai |
| tools/identity-provisioner-cli | N/A | N/A | N/A | Trong reactor root; không thấy job CI riêng |

**Evidence:** `pom.xml`, `services/*/pom.xml`, `services/*/Dockerfile`, `deploy/kubernetes/local/*.yaml`, `services/*/src/main/resources/db/migration/`, `services/*/src/main/resources/application.yml`.

### 3.4 Tests / quality / security tooling
- **AS-IS có:** JUnit/Spring Boot Test/Testcontainers trong nhiều module (evidence: dependencies + test sources, ví dụ identity-provisioner integration tests).
- **AS-IS không thấy:** JaCoCo, SonarQube/SonarCloud config, SpotBugs/Checkstyle/PMD, OWASP Dependency-Check, Trivy, SBOM generation, SAST/DAST workflow (`rg` không có match trong pom/workflow).
- **GAP:** không có quality gate tự động ngoài `mvn verify`/test pass; không có coverage threshold có cơ sở; không có scan image/dependency/secret policy ngoài gitleaks.

## 4) Frontend (AS-IS)
- **Monorepo frontend** bằng npm workspaces: `frontend/package.json` (`workspaces: apps/*, packages/*`).
- Apps: `internet-banking` (3000), `admin-portal` (3001), `teller-portal` (3002) (`frontend/apps/*/package.json`).
- Packages: `api-contracts`, `auth-utils`, `ui` (`frontend/packages/*`).
- Stack: Next.js `16.4.6`, React `19.3.0`, TypeScript `^5`, ESLint `^9`, `eslint-config-next`, `next-auth ^5.0.0-beta.32`.
- Scripts/app: `lint`, `typecheck` (`tsc --noEmit`), `test` (`node --test`), `build`, `dev/start`.
- Lockfile: có `frontend/package-lock.json` (không thấy pnpm/yarn lock).
- Tests: có test Node ở `frontend/test/*.mjs`, `frontend/apps/*/test/*.mjs`, `frontend/packages/*/test/*.mjs`.
- Env examples: có `frontend/apps/internet-banking/.env.example`, `frontend/apps/admin-portal/.env.example`; **chưa thấy** `frontend/apps/teller-portal/.env.example`.
- Docker/K8s cho frontend: **không thấy Dockerfile/K8s manifest frontend**.

**GAP:** CI hiện tại không chạy lint/typecheck/test/build frontend.

## 5) Infrastructure / Runtime (AS-IS)

### 5.1 Local Docker Compose
- `deploy/local/docker-compose.yml` có: Postgres 17.12, Keycloak 26.1.3, Kafka 3.9.0 (KRaft), Kafka UI, Mailpit.
- Có healthchecks cho Postgres/Keycloak/Kafka/Mailpit.
- Postgres init scripts mount từ `deploy/local/postgres/init`; có script tạo role/schema migrator/app (`10-create-service-roles.sh`).
- `.env.example` cung cấp biến hạ tầng + DB passwords + một số Keycloak/OIDC vars; nhiều secret là placeholder `replace-with-*`.

### 5.2 Kubernetes local overlay
- `deploy/kubernetes/local/kustomization.yaml` gồm 12 service manifests + `runtime-config.yaml` + `external-infrastructure.yaml`.
- `external-infrastructure.yaml` dùng `ExternalName` tới `host.minikube.internal` cho `postgres`, `keycloak`, `kafka` (local bridge pattern).
- `runtime-config.yaml` chứa URL nội bộ cluster + Keycloak issuer/JWKS/token endpoints + `KAFKA_BOOTSTRAP_SERVERS`.
- Service manifests có `startup/liveness/readiness` probe tới `/actuator/health/*`, `runAsNonRoot`, `allowPrivilegeEscalation: false`, drop ALL caps.
- Image pattern local: `core-banking/<service>:ci`, `imagePullPolicy: IfNotPresent`.
- Secrets tham chiếu bằng `secretKeyRef` (DB credentials + một số client credentials). README hướng dẫn tạo secret thủ công/script; không commit secret.
- `deploy/local/setup-minikube-local.sh` hỗ trợ tạo `.env` local nếu thiếu, start compose, start minikube, tạo secrets, build/load images, apply overlay.

### 5.3 Production K8s
- `deploy/kubernetes/production/README.md` là **gate only** (chưa có overlay production).
- Chưa quyết định registry/cluster/secret store/ingress/TLS/resource budget/rollout policy (cũng nêu trong README).

## 6) CI hiện tại (AS-IS)

### 6.1 Workflow `.github/workflows/ci.yml`
- Trigger: `push` lên `main`, `pull_request`.
- Permissions global: `contents: read`.
- Jobs:
  - `secret-scan`: gitleaks full history (`fetch-depth: 0`, action `gitleaks/gitleaks-action@v2.3.9`).
  - 10 job service riêng lẻ (`service-template`, `identity-service`, `party-service`, `branch-service`, `corporate-service`, `account-service`, `ledger-service`, `transfer-service`, `payment-service`, `api-docs-service`, `notification-service`): checkout + setup-java 21 + cache maven + install `platform-error-contract` + `mvnw -f services/<service>/pom.xml verify`.
  - `workspace-verify`: chạy `./mvnw -B -ntp clean verify` (reactor full), tổng hợp test counts từ surefire XML vào job summary, build Docker images cho mọi service có Dockerfile, chạy smoke test `api-docs-service`.

### 6.2 GAP trong CI hiện tại
- **Thiếu service jobs riêng lẻ:** `audit-service`, `reporting-service`, `identity-provisioner` không có job riêng trong workflow (dù có trong reactor/Docker/K8s hoặc tests).
- **Không có frontend CI** (lint/typecheck/test/build).
- **Không có path filtering / changed-service detection** (mọi PR/push main chạy gần như toàn bộ).
- **Không có artifact publishing** (JAR/image/SBOM/test report upload như artifact hành động chuẩn bị release).
- **Không có security scan** cho dependency/image/IaC ngoài gitleaks.
- **Không có container image scan/push registry**; chỉ build local tag `core-banking/<service>:ci`.
- **Dockerfile không tối ưu cho CI build cache** (copy JAR đã build sẵn; không multi-stage build từ source trong Dockerfile).
- **Action pinning chưa theo SHA** (dùng tag `@v4`, `@v2.3.9`).
- **Branch protection / required checks / environment approvals**: UNKNOWN (không kiểm chứng được từ repo).

## 7) CD / Deployment (AS-IS)

### 7.1 Thực tế có bằng chứng
- Có Dockerfiles cho 13 services (trừ identity-provisioner).
- Có Docker Compose local cho infra (không phải app stack đầy đủ).
- Có K8s local overlay cho 12 services + script setup minikube local.
- Có smoke script cho `api-docs-service` container health/metrics.

### 7.2 Chưa có bằng chứng
- **Không có CD workflow** deploy dev/staging/prod.
- **Không có container registry** (GHCR/ECR/etc) được cấu hình trong repo/workflow.
- **Không có production overlay/manifests** (chỉ README gate).
- **Không có GitOps/Argo CD config**.
- **Không có release/versioning strategy tự động** (tagging image/semver/changelog) trong workflow.
- **Không có rollback automation**.
- **Không có smoke/regression post-deploy pipeline** cho môi trường thật.

### 7.3 Database migration (AS-IS)
- Migrations tồn tại dưới `services/*/src/main/resources/db/migration`.
- Runtime Flyway behavior **không đồng nhất** giữa services (`enabled true/false/mặc định`).
- Chỉ identity-service có cấu hình `flyway-maven-plugin` rõ ràng; README identity/party có hướng dẫn chạy migrate thủ công.
- `deploy/local` có bootstrap role/schema script; không có pipeline migration an toàn cho môi trường triển khai.
- **GAP:** chưa có migration CI gate (validate/info/migrate dry-run strategy), chưa có chính sách backward-compatible migration + rollout order.

## 8) Observability / Ops (AS-IS)
- Actuator health probes được dùng (`/actuator/health/liveness`, `/actuator/health/readiness`) và K8s manifests có probe.
- Prometheus/Grafana: **UNKNOWN/không thấy manifests/config trong repo** (chỉ nhắc trong mục tiêu audit).
- Logging/tracing: có Micrometer tracing deps ở một số service (pom) và config tracing trong app config; mức triển khai quan sát end-to-end UNKNOWN.

## 9) Tổng hợp GAP chính (ưu tiên)
1. **CI coverage chưa đầy đủ**: thiếu frontend CI; thiếu job riêng cho audit/reporting/identity-provisioner; chưa có path-based build.
2. **Chưa có CD**: không registry publish, không deploy env, không approval/rollback.
3. **Security/quality gates còn hở**: không SCA/image scan/SAST/IaC scan/coverage gate; action chưa pin SHA.
4. **Migration & release governance chưa chuẩn hóa**: Flyway behavior không đồng nhất, không có migration pipeline policy.
5. **Production readiness chưa có bằng chứng**: không có production overlay/secret store/ingress policy/ArgoCD.
6. **Thiếu Dockerfile/K8s cho identity-provisioner** (nếu service này dự kiến deploy như service runtime).
7. **Frontend chưa có container/deploy spec** (nếu deploy cùng nền tảng).

## 10) UNKNOWN / NEED VERIFICATION (cần Developer xác nhận)
- Có môi trường Development/Staging/Production thực tế nào ngoài local không?
- Có container registry chuẩn (GHCR/org registry) và naming convention chưa?
- Có Kubernetes cluster(s) thật không? ai vận hành? namespace/network policy/TLS/ingress?
- Branch protection rules / required checks / CODEOWNERS policy trên GitHub?
- `identity-provisioner` có cần đóng gói deploy runtime (Docker/K8s/CD) hay chỉ là internal tool/service đặc biệt?
- Frontend có được deploy container/K8s hay nền tảng khác (Vercel/static hosting)?
- Chiến lược secrets production (External Secrets/Vault/SM/KMS) và quy trình cấp phát.
- Chính sách migration DB khi deploy (ai chạy, lúc nào, rollback/how-to-handle failed migration).
- Mức quality gate mong muốn (coverage/vuln severity threshold) theo risk appetite của team.
