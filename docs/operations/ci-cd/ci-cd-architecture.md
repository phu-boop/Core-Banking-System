# CI/CD Architecture (TO-BE) — Core-Banking-System

## 1) Nguyên tắc thiết kế
- **Không phá vỡ AS-IS**: tận dụng GitHub Actions + Maven reactor + Dockerfiles/K8s local hiện có.
- **Tăng kiểm soát rủi ro banking**: tách CI/CD, quality gates bắt buộc, không deploy prod tự động, không migration destructive tự động.
- **Phù hợp quy mô hiện tại**: monorepo, team nhỏ/vừa, hạ tầng production chưa xác nhận.
- **Incremental rollout**: bắt đầu từ CI đầy đủ, sau đó containerization/publish, rồi CD dev/staging, cuối cùng prod.

## 2) Đánh giá công cụ (research + fit với repo)

| Công cụ | Vai trò | Ưu điểm | Nhược điểm / chi phí | Fit với repo hiện tại | Khuyến nghị |
|---|---|---|---|---|---|
| **GitHub Actions** | CI/CD orchestrator | Native với GitHub, dễ tích hợp PR checks, OIDC, environments/approvals, cache/artifacts | YAML có thể phình to; runner phút/phí nếu private scale lớn | Đã có workflow `.github/workflows/ci.yml` | **CHỌN (Phase 1-5)** |
| **GitLab CI/CD** | CI/CD orchestrator | Mạnh nếu dùng GitLab end-to-end | Phải migrate SCM/permission model | Repo đang ở GitHub | **KHÔNG chọn** |
| **Jenkins** | CI/CD server | Linh hoạt cao | Vận hành nặng (server/plugin/upgrade/security) | Không có hạ tầng Jenkins evidence | **KHÔNG chọn cho giai đoạn đầu** |
| **Docker** | Build/package runtime | Chuẩn đóng gói, phù hợp K8s/local compose | Cần chuẩn hóa Dockerfile/scan/tagging | Đã có Dockerfile 13 services + smoke docker run | **CHỌN** |
| **GHCR** | Container registry | Gần GitHub Actions, hỗ trợ OIDC/permissions, dễ private image | Cần quản lý quyền package/lifecycle | Repo chưa có registry config nhưng GitHub-native | **CHỌN (TO-BE)** |
| **SonarQube/SonarCloud** | Code quality/SAST-lite | Quality gate, hotspot, maintainability | Cần host (SonarQube) hoặc license/org setup (Cloud) | Chưa có config | **CHỌN SonarCloud hoặc self-hosted SonarQube ở Phase 2+ (OPTIONAL theo ngân sách)** |
| **Trivy** | SCA/image/fs/config scan | Nhanh, dễ thêm vào GHA, OSS | Cần tune noise/ignore có kiểm soát | Phù hợp Docker + Maven repo | **CHỌN** |
| **Argo CD** | GitOps CD cho K8s | Audit trail tốt, drift detection, rollback Git-based | Cần K8s vận hành trưởng thành | Chỉ có local K8s manifests, prod chưa có overlay | **CHỈ chọn Phase 6 khi có K8s thật** |

## 3) Kiến trúc TO-BE đề xuất (phù hợp hiện tại)

### 3.1 Stack đề xuất (MVP -> mở rộng)
- **CI/CD orchestrator:** GitHub Actions.
- **Build/Test:** Maven Wrapper + JDK 21; Node/npm cho frontend.
- **Container:** Docker Buildx.
- **Registry:** GHCR (`ghcr.io/<owner>/<repo>/<image>` hoặc naming chuẩn org).
- **Security/Quality:** Gitleaks (đã có) + Trivy (fs + image) + Dependency Review/CodeQL (tùy licensing/org) + Sonar (Phase 2 nếu duyệt).
- **CD:** GitHub Actions Environments + manual approval cho staging/prod promotion; Argo CD chỉ khi có cụm K8s production/staging chính thức.
- **Migration:** Flyway migrate thủ công/job có kiểm soát theo service + backward-compatible SQL policy (không auto destructive).

### 3.2 Không chọn ngay (và lý do)
- Jenkins/GitLab CI: thêm chi phí vận hành/migration, không cần thiết khi đã dùng GitHub.
- Argo CD ngay lập tức: chưa có bằng chứng production K8s/overlay/secret store/ingress.
- Full platform (service mesh, progressive delivery phức tạp): vượt quy mô hiện tại.

## 4) Kiến trúc pipeline (Mermaid)

### 4.1 CI flow (PR / push)
```mermaid
flowchart TD
    A[Developer PR/Push] --> B[GitHub Actions: CI]
    B --> C[Preflight: secret scan + path filter]
    C --> D1[Backend CI Matrix\nchanged services + shared libs]
    C --> D2[Frontend CI Matrix\nchanged apps/packages]
    C --> D3[Infra/Lint Docs Checks\n(optional)]
    D1 --> E1[Maven compile + unit/integration tests]
    D1 --> E2[JaCoCo report (Phase 2)]
    D1 --> E3[Trivy fs/SCA scan]
    D2 --> F1[npm ci + lint + typecheck + test]
    D2 --> F2[npm build]
    E1 --> G[Quality Gate]
    E2 --> G
    E3 --> G
    F1 --> G
    F2 --> G
    G -->|pass| H[Build Docker images (no push on PR)]
    G -->|fail| X[Block merge]
    H --> I[Publish test/security reports]
```

### 4.2 CD flow (trunk-based, controlled)
```mermaid
flowchart TD
    A[Merge to main / tag release] --> B[CI green + required checks]
    B --> C[Build immutable images]
    C --> D[Scan images with Trivy]
    D --> E[Push to GHCR]
    E --> F[Deploy Dev/Staging (auto or 1-click)]
    F --> G[Smoke tests + health checks]
    G --> H{Manual approval?}
    H -->|No| S[Stop - no prod deploy]
    H -->|Yes| I[Prod pre-deploy checks\nbackup/migration plan/window]
    I --> J[Run backward-compatible migration job (controlled)]
    J --> K[Deploy production]
    K --> L[Post-deploy smoke/monitoring]
    L --> M{Healthy?}
    M -->|Yes| N[Complete]
    M -->|No| R[Rollback app + incident runbook]
```

### 4.3 Environment promotion model
```mermaid
flowchart LR
    Dev[Development\n(local/minikube/ephemeral)] --> Stg[Staging\n(NEED VERIFICATION)]
    Stg -->|Manual approval + release checklist| Prod[Production\n(NEED VERIFICATION)]
```

## 5) Microservices build strategy (TO-BE)

### 5.1 Vấn đề AS-IS
- Có cả job per-service và `workspace-verify` full reactor; nhưng thiếu 3 service jobs (`audit-service`, `reporting-service`, `identity-provisioner`).
- PR nào cũng chạy gần full (tốn thời gian/runner).
- `workspace-verify` đang vừa test vừa build Docker images và smoke (trộn trách nhiệm).

### 5.2 Chiến lược đề xuất
- **Phase 1 (ổn định):** giữ full reactor verify làm "required gate" để an toàn với dependency chéo.
- **Phase 2 (tối ưu):** thêm path filter (`dorny/paths-filter` hoặc tương đương) để:
  - chạy job service khi `services/<name>/**` đổi
  - chạy toàn bộ khi `platform-error-contract/**`, root `pom.xml`, `.mvn/**`, `mvnw*`, workflow chung đổi
  - chạy frontend khi `frontend/**` đổi
- **Song song hóa:** matrix theo service/app; tách job lint/test/build image.
- **Cache:** Maven cache (đã có), Node cache theo `frontend/package-lock.json`.
- **Reusable workflows:** `reusable-backend-ci.yml`, `reusable-frontend-ci.yml`, `reusable-docker-build.yml` để giảm lặp.

### 5.3 Rule dependency (bắt buộc)
- Nếu đổi `platform-error-contract` hoặc parent/build config chung => **build/test tất cả backend modules liên quan**.
- Nếu đổi `frontend/packages/*` => test/build tất cả frontend apps dùng workspace.
- Nếu đổi migration/env contract => chạy verify service + integration checks liên quan.

## 6) Trách nhiệm pipeline theo loại artifact

### Backend service
- Build: `./mvnw -B -ntp` (reactor/module-specific theo phase)
- Test: surefire (và failsafe nếu tách integration sau này)
- Package: Spring Boot JAR
- Container: Docker image từ Dockerfile (sau khi chuẩn hóa build context)

### Frontend app
- Install: `npm ci` tại `frontend/`
- Lint/typecheck/test/build theo workspace
- Container (TO-BE, nếu deploy container): Dockerfile riêng cho từng Next.js app (chưa có AS-IS)

### Shared libs
- `platform-error-contract`: bắt buộc verify/install khi đổi; trigger downstream.
- `frontend/packages/*`: lint/typecheck/test + consumer app builds.

## 7) Kiến trúc bảo mật vận hành (tóm tắt)
- OIDC cho cloud/registry auth khi có thể; tránh long-lived secrets.
- `permissions:` tối thiểu ở workflow/job.
- Environment protection rules cho staging/prod.
- Pin action theo SHA (Phase 2 hardening).
- Tách secret theo environment; không đưa secret vào image layers/logs.

## 8) Quyết định kiến trúc (đề xuất)
- **ADOPT now:** GitHub Actions, Docker, GHCR, Trivy, gitleaks, path-filter matrix.
- **ADOPT later:** SonarCloud/SonarQube, CodeQL (nếu phù hợp), Argo CD.
- **DEFER:** tự host Jenkins/GitLab, progressive delivery phức tạp, multi-cluster rollout.

## 9) Điều kiện để triển khai CD production
- Có production Kubernetes overlay + registry + secret store + ingress/TLS + owner vận hành.
- Có môi trường staging xác nhận chạy được smoke tests.
- Có quy trình backup/restore + migration runbook được duyệt.
- Có branch protection + required checks + approval rules.
