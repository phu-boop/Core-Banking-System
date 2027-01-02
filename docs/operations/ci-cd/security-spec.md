# Security Spec — CI/CD (TO-BE)

## 1) Mục tiêu
- Bảo vệ chuỗi cung ứng phần mềm (supply chain) và pipeline CI/CD cho hệ thống core banking.
- Ngăn rò rỉ secrets, giảm rủi ro dependency/image/container/config.
- Đảm bảo mọi thay đổi triển khai đều có truy vết, kiểm soát quyền và phê duyệt phù hợp.

## 2) Phạm vi & nguyên tắc
- Áp dụng cho: GitHub Actions workflows, build/test artifacts, Docker images, Kubernetes manifests, secrets/config, DB migration jobs.
- Nguyên tắc:
  - **Least privilege** cho `GITHUB_TOKEN`, runner, service account, DB credentials.
  - **No secrets in source/image/logs** (kể cả CI logs/artifacts).
  - **Immutable artifacts** (image digest/SHA tag) cho môi trường staging/prod.
  - **Defense in depth**: secret scan + SCA + image scan + review + approval.
  - **Banking safety**: không auto-deploy prod, không auto-run destructive migration.

## 3) Hiện trạng (AS-IS) — bằng chứng
- Có secret scan gitleaks trong `.github/workflows/ci.yml` (`gitleaks/gitleaks-action@v2.3.9`, full history checkout).
- Workflow permissions global: `contents: read` (`.github/workflows/ci.yml`).
- Không thấy Dependabot/CODEOWNERS/SECURITY policy trong repo (`.github/`, root).
- Không thấy SCA/image scan/SAST/IaC scan trong workflow/pom.
- Actions dùng tag version (`actions/checkout@v4`, `actions/setup-java@v4`) — chưa pin SHA.
- Secrets local dùng `.env`/`.env.example`; `.gitignore` đã ignore `.env`, key/cert/keystore patterns.
- K8s local dùng `secretKeyRef` cho DB/app credentials; `deploy/kubernetes/README.md` hướng dẫn tạo secret thủ công/script, không commit secret.
- Production overlay chưa có (gate ở `deploy/kubernetes/production/README.md`).

## 4) Kiểm soát bảo mật CI (TO-BE)

### 4.1 Quản lý secrets
- Dùng **GitHub Actions Secrets** cho CI; **Environment secrets** cho CD theo môi trường.
- Tách rõ: `DEV` / `STAGING` / `PROD` (NEED VERIFICATION môi trường thực tế).
- Cấm:
  - hardcode secret trong workflow/YAML/source/Dockerfile/K8s manifest commit
  - echo secret ra logs
  - upload secret-containing files làm artifact
- Masking: dựa vào GitHub secret masking; tránh in env dump.
- Rotation: định kỳ và khi nghi ngờ lộ; có owner chịu trách nhiệm (NEED VERIFICATION).
- OIDC ưu tiên cho cloud/registry access (tránh long-lived cloud keys).

### 4.2 Quyền truy cập pipeline
- Set `permissions` tối thiểu ở top-level và override ở job khi cần.
  - CI mặc định: `contents: read`.
  - Publish image job: thêm `packages: write` (và `id-token: write` nếu dùng OIDC/provenance).
  - Không cấp `write` nếu không cần.
- Dùng GitHub **Environments** cho staging/prod với required reviewers/approval.
- Branch protection (TO-BE, cần cấu hình GitHub): required checks, PR review, restrict force-push/delete.
- CODEOWNERS cho `.github/workflows/`, `deploy/`, `pom.xml`, security docs (TO-BE).

### 4.3 Hardening GitHub Actions
- Pin actions theo **commit SHA** (khuyến nghị GitHub security hardening); ghi chú version tag bên cạnh để dễ audit.
- Hạn chế `pull_request_target`; mặc định dùng `pull_request`.
- Không checkout/execute untrusted PR code với secrets.
- Chỉ dùng actions uy tín; review trước khi nâng cấp.
- Tách workflow CI và CD; job deploy chỉ chạy từ protected branch/tag.
- Dùng concurrency cho deploy env để tránh race.

## 5) Bảo mật artifact & supply chain

### 5.1 Dependency / SCA
- Bật **dependency review** trên PR (GitHub) hoặc Trivy FS scan.
- Trivy FS scan repo (Maven + npm lockfile) trong CI.
- (Optional/Phase 2+) CodeQL cho Java/JS; Dependabot security updates.
- Chính sách xử lý:
  - `Critical/High`: block merge/deploy trừ khi có exception có owner + expiry.
  - `Medium/Low`: theo dõi backlog.

### 5.2 Container image security
- Build image từ Dockerfile được review; ưu tiên multi-stage build (TO-BE) để giảm attack surface.
- Scan image bằng Trivy trước push/deploy.
- Base image: dùng tag phiên bản rõ ràng (AS-IS: `eclipse-temurin:21-jre`); cân nhắc digest pinning ở Phase 2.
- Không chạy container as root (AS-IS Dockerfiles/K8s đã có `USER 10001:10001`, `runAsNonRoot`).
- Không bake secrets/config nhạy cảm vào image.
- Push image lên GHCR với tag immutable (`sha-*`) + digest.

### 5.3 SBOM / provenance (khuyến nghị)
- Tạo SBOM (Syft/Trivy) cho image hoặc repo ở Phase 3+.
- Lưu provenance/attestation cho image release (GitHub artifact attestations/cosign) nếu org policy cho phép.
- Lưu metadata release: git SHA, image digest, workflow run ID.

## 6) Bảo mật hạ tầng & runtime

### 6.1 Kubernetes / runtime controls (TO-BE cho staging/prod)
- Namespace tách theo môi trường.
- NetworkPolicy mặc định deny/allowlist cần thiết (DB/Kafka/Keycloak/internal services).
- Ingress/TLS bắt buộc cho endpoints public; internal-only cho service-to-service.
- Resource requests/limits + PodDisruptionBudget cho service quan trọng.
- Secret management: External Secrets Operator/Vault/Cloud Secret Manager (NEED VERIFICATION).
- ServiceAccount riêng per workload; không dùng default SA quyền rộng.
- ImagePullPolicy và admission policy chặn image không trusted/digest không hợp lệ (Phase nâng cao).

### 6.2 Database & migration security
- Tách credential `migrator` (DDL) và `app` (DML tối thiểu) — AS-IS local đã tách role.
- Không chạy migration destructive tự động (`clean/drop/undo/repair` chỉ manual có kiểm soát).
- Audit log cho migration job (ai chạy, khi nào, version).
- Backup/restore test định kỳ cho production (NEED VERIFICATION).

## 7) Policy gates (đề xuất)

| Gate | Khi nào | Blocking | Ghi chú |
|---|---|---:|---|
| Gitleaks secret scan | PR/push | Có | Đã có AS-IS |
| Build + unit/integration tests | PR/push | Có | Maven/Node |
| Dependency/SCA scan | PR/push/nightly | Có (High/Critical) | Trivy/Dependency Review |
| Image scan | Build image/main | Có (High/Critical) | Trivy image |
| IaC/K8s manifest scan | PR khi đổi deploy | Nên có | Trivy config/kubeconform |
| Manual approval | Deploy staging/prod | Có (prod) | GitHub Environment |
| Migration review checklist | Trước deploy có DB change | Có | Không destructive |

## 8) Logging, audit, incident
- Không log secrets/PII nhạy cảm; mask token/authorization headers.
- Giữ artifact CI (test report, scan report) theo retention policy.
- Lưu audit trail: PR, commit SHA, workflow run, approver, image digest, migration version.
- Có runbook sự cố: secret leak, compromised dependency, failed deploy, failed migration.

## 9) GAP & hành động ưu tiên
1. Pin GitHub Actions theo SHA.
2. Thêm Trivy FS + image scan.
3. Thêm frontend CI và security checks cho npm ecosystem.
4. Tạo CODEOWNERS + Dependabot + SECURITY policy.
5. Thiết lập Environment protection/approval cho CD.
6. Chuẩn hóa migration security policy và secrets cho staging/prod (khi hạ tầng sẵn sàng).

## 10) Tài liệu tham chiếu (official)
- GitHub Actions security hardening / secure use / secrets / GITHUB_TOKEN permissions / OIDC: https://docs.github.com/en/actions
- GitHub Actions publishing Docker images / GHCR: https://docs.github.com/en/actions/tutorials/publish-packages/publish-docker-images
- Trivy Action (Aqua Security): https://github.com/aquasecurity/trivy-action
- Trivy docs: https://aquasecurity.github.io/trivy/
- OWASP CI/CD Security guidance (principles): https://owasp.org/www-project-top-10-ci-cd-security-risks/
