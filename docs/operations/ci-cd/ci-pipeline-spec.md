# CI Pipeline Spec (TO-BE)

## 1) Mục tiêu
- Bảo đảm mọi thay đổi backend/frontend đều được build/test/scan trước merge.
- Giảm rủi ro hồi quy cho hệ thống banking (auth, transfer, ledger, audit, notification).
- Tối ưu thời gian chạy CI nhưng không đánh đổi tính đúng đắn khi có shared dependency.

## 2) Trigger & branch model (đề xuất)
- `pull_request` -> chạy CI bắt buộc (không publish image, không deploy).
- `push` -> `main` -> chạy CI đầy đủ + build/publish image (nếu phase CD container được bật).
- `workflow_dispatch` -> cho phép chạy thủ công (debug/re-run có kiểm soát).
- Optional: `schedule` nightly cho security scan sâu hơn (không block PR).

**Branch protection (TO-BE, cần cấu hình GitHub):** require CI checks pass, no force-push main, PR review tối thiểu 1-2 người (theo policy team).

## 3) CI hiện trạng (AS-IS) cần thay đổi
- Đã có: gitleaks, per-service Maven verify (10 services), full reactor verify, docker build images, smoke `api-docs-service`.
- Thiếu: frontend CI, audit/reporting/identity-provisioner jobs, path filtering, artifacts chuẩn, image/dependency scan, cache tối ưu, reusable workflows.

## 4) Thiết kế pipeline tổng thể

### 4.1 Stage A — Preflight (nhanh)
1. Checkout (full history chỉ khi cần secret scan history; còn lại shallow).
2. Secret scan (gitleaks) — giữ AS-IS.
3. Detect changes (paths-filter) để quyết định matrix.
4. Lint workflow/config cơ bản (actionlint/shellcheck) — optional nhưng nên có.

### 4.2 Stage B — Backend CI
Áp dụng cho module bị ảnh hưởng hoặc toàn bộ reactor khi có thay đổi shared.

**Bước chuẩn (mỗi backend job):**
1. Checkout
2. Setup Java 21 (Temurin) + Maven cache
3. `./mvnw -B -ntp -f platform-error-contract/pom.xml install` (nếu chạy module lẻ) hoặc dùng reactor
4. Compile + test: `./mvnw -B -ntp -f services/<service>/pom.xml verify` (module mode) / `./mvnw -B -ntp clean verify` (reactor mode)
5. Upload surefire/failsafe reports + test summary
6. (Phase 2) Jacoco report + coverage gate (ngưỡng cần team duyệt)

**Backend matrix đề xuất (service-level):**
- account-service
- api-docs-service
- audit-service
- branch-service
- corporate-service
- identity-provisioner
- identity-service
- ledger-service
- notification-service
- party-service
- payment-service
- reporting-service
- service-template (optional build-only nếu chỉ là template)
- transfer-service
- tools/identity-provisioner-cli (build/test riêng nếu được dùng)

> Lưu ý: repo hiện có `workspace-verify` chạy full reactor (tốt cho an toàn). Không bỏ ngay; chuyển thành required gate cho tới khi path-filter + dependency graph được chứng minh ổn.

### 4.3 Stage C — Frontend CI
Chạy khi có thay đổi `frontend/**` hoặc workflow frontend đổi.

**Bước chuẩn:**
1. Checkout
2. Setup Node.js (LTS được team chọn; NEED VERIFICATION phiên bản chuẩn) + npm cache
3. `npm ci` (tại `frontend/`)
4. Lint: `npm run lint --workspaces --if-present` hoặc theo app/package matrix
5. Typecheck: `npm run typecheck --workspaces --if-present`
6. Test: `npm test --workspaces --if-present` / `node --test` theo workspace
7. Build: `npm run build --workspace <app>` cho `internet-banking`, `admin-portal`, `teller-portal`
8. Upload build logs/test results nếu có

**Frontend matrix đề xuất:**
- Apps: `internet-banking`, `admin-portal`, `teller-portal`
- Packages: `api-contracts`, `auth-utils`, `ui` (lint/typecheck/test nếu có script)

### 4.4 Stage D — Security & Quality (CI)
- Secret scan: gitleaks (đã có) — blocking.
- Dependency/SCA scan: Trivy filesystem scan (repo) + Maven dependency review.
- Image scan: Trivy image scan sau khi build image (PR có thể build local không push).
- SAST: CodeQL (Java/JS) nếu bật trên GitHub org/repo (NEED VERIFICATION licensing/enablement).
- SonarQube/SonarCloud: Phase 2 (optional theo chi phí/quyết định).

### 4.5 Stage E — Container build (CI confidence)
- Build Docker image cho services có Dockerfile (AS-IS đã làm trong `workspace-verify`).
- Tách thành job riêng `container-build` sau backend test pass.
- PR: build only (no push). Main/tag: build + scan + push (sang CD spec).
- Smoke test: giữ `api-docs-service` và mở rộng dần service có health endpoint ổn định.

## 5) Microservices strategy (chi tiết)

### 5.1 Path-based triggering (đề xuất)
- `services/<svc>/**` -> build/test `<svc>` (+ smoke/container nếu cần)
- `platform-error-contract/**` hoặc `pom.xml` hoặc `.mvn/**` hoặc `mvnw*` -> build/test tất cả backend
- `frontend/apps/<app>/**` -> CI cho app đó
- `frontend/packages/<pkg>/**` -> CI packages + tất cả apps phụ thuộc (an toàn ban đầu: chạy cả 3 apps)
- `.github/workflows/**` -> chạy full CI tối thiểu để xác minh pipeline

### 5.2 Tránh build sai do dependency chéo
- Giữ `workspace-verify` (full reactor) là required cho đến khi có bằng chứng dependency graph ổn định.
- Với thay đổi shared contract/build root: luôn full backend verify.
- Với service không có Dockerfile/K8s (identity-provisioner): vẫn phải CI test/build nếu nằm trong reactor.

### 5.3 Parallelization & caching
- Matrix jobs song song theo service/app.
- Maven cache: `actions/setup-java` cache maven (AS-IS) + cân nhắc restore keys.
- Node cache: `actions/setup-node` cache npm với `frontend/package-lock.json`.
- Docker cache: Buildx GHA cache (khi chuyển sang buildx).

## 6) Test strategy trong CI

### 6.1 Backend
- **Unit tests**: bắt buộc (`mvn verify`).
- **Integration tests (Testcontainers)**: hiện đã có trong nhiều module (AS-IS); chạy trong CI với Docker daemon runner.
- **DB migration checks**: thêm bước `flyway:validate`/`migrate` trên DB sạch cho services có migration (Phase 2), dùng secrets/env test ephemeral.

### 6.2 Frontend
- **Lint + typecheck + unit tests (`node --test`) + build** bắt buộc cho apps bị ảnh hưởng.
- E2E/browser tests: chưa thấy bằng chứng; **NEED VERIFICATION** nếu cần thêm Playwright sau.

### 6.3 Contract/integration
- API contracts package (`frontend/packages/api-contracts`) phải có test/lint/typecheck.
- Smoke container tối thiểu: `api-docs-service` (đã có). Mở rộng theo service health readiness ổn định.

## 7) Quality gates (đề xuất mức tối thiểu)
**Blocking (PR merge):**
- Secret scan pass.
- Backend verify pass (affected services + full reactor rule theo trigger).
- Frontend lint/typecheck/test/build pass (affected).
- Không có lỗi build Docker cho services có Dockerfile.
- Trivy không có Critical/High chưa được triage (Phase 2; policy severity cần duyệt).

**Non-blocking ban đầu (để tránh ngưỡng tùy tiện):**
- Coverage report publish (không đặt % fail cứng ngay nếu chưa baseline).
- Sonar quality gate (informational ở Phase 2 đầu, sau đó blocking khi baseline ổn).

## 8) Artifacts & reporting
- Upload test reports (JUnit XML) per job.
- Job summary aggregate (đã có cho workspace-verify; mở rộng cho frontend/backend matrix).
- Upload Trivy SARIF/report.
- Upload image digest/tag metadata (khi push).

## 9) Required checks đề xuất (GitHub branch protection)
- `secret-scan`
- `backend-ci` (matrix aggregated) / `workspace-verify` (tạm thời)
- `frontend-ci` (matrix aggregated)
- `container-build` (PR build-only)
- `security-scan` (theo phase)

Tên job hiện tại sẽ thay đổi khi refactor workflow; cần cập nhật branch protection cùng lúc.
