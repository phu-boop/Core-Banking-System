# CD Pipeline Spec (TO-BE)

> **Trạng thái tài liệu:** Đây là bản thiết kế 7-phase ban đầu (AS-IS historical snapshot + TO-BE). Các mục AS-IS dưới đây phản ánh **thời điểm trước khi implement Phase 1/2**, không còn mô tả chính xác HEAD hiện tại. Phần **Đối chiếu HEAD (static, chưa runtime)** tóm tắt những gì đã có trong source; chi tiết luồng CD hiện tại nằm ở [`docs/operations/kubernetes/cd-pipeline-spec.md`](../kubernetes/cd-pipeline-spec.md).
>
> **Phân biệt validation:** các bước Phase 1 (R1/R3) và R2 Steps 1–5 chỉ được **static-validated / offline harness / no-op rehearsal**; **chưa có CI `main` success, publish success, 17 image digest thật, hay CD deploy digest thật nào được xác nhận runtime**. Không có cam kết triển khai production.

### Đối chiếu HEAD (static validation — KHÔNG phải runtime PASS)
- `.github/workflows/ci.yml`: 7 job (`secret-scan`, `hermetic-check`, `contract-check`, `unit-test`, `integration-test`, `workspace-verify`, `frontend-verify`), `contents: read`, T4 baseline gate (`totalFloor=412`, 17 module, 24 required test classes), Docker build `:ci` + `workspace-smoke.sh`, frontend Node 22.
- `.github/workflows/publish.yml`: `workflow_run` `CI` (`completed`, `main`) + `workflow_dispatch`, `CI_SHA = workflow_run.head_sha`, xác minh checkout/CI run/branch/SHA, 14 services + 3 frontend = 17 image, `packages: write` giới hạn ở 2 job publish, phát hành artifact `image-digests` (`image-digests.json`, `@sha256:`).
- `.github/workflows/cd-deploy.yml`: `workflow_dispatch` only, runner `self-hosted,linux,local-k8s`, Environment `local-minikube`, `concurrency: local-minikube-deploy` (`cancel-in-progress: false`), `auto_rollback_on_failure` mặc định `false`, khôi phục/upload state `deployment-state` (retention 90d), fail-closed trước `kubectl`.
- `deploy/local/deploy-digests.sh`: journal v2 (`active_tx` + `history` 20 tx) với `fcntl.flock` + atomic write, `--rollback` / `--rollback-on-failure`, rollback image-only về `previous_images`, không đụng DB/migration.
- Đã có Dockerfile cho cả 17 image (14 services + 3 frontend), bao gồm `identity-provisioner`; **chưa có production overlay**, chưa có bằng chứng môi trường Dev/Staging/Production thực tế.

## 1) Mục tiêu
- Chuẩn hóa đường đi từ artifact đã qua CI -> deploy có kiểm soát theo môi trường.
- Đảm bảo an toàn cho banking: approval, rollback, migration kiểm soát, không leak secrets.
- Phù hợp thực tế repo: có Docker/K8s local manifests và CD local đã implement ở mức source, nhưng **chưa có production overlay** và **chưa có deploy runtime thành công**.

## 2) Trạng thái hiện tại lúc lập thiết kế (AS-IS historical — đã cũ tại HEAD)
- Có Dockerfile cho 13 services; không có Dockerfile cho `identity-provisioner` *(đã bổ sung tại HEAD)*.
- Có K8s local overlay (`deploy/kubernetes/local/*`) và script `deploy/local/setup-minikube-local.sh`.
- `deploy/kubernetes/production/README.md` chỉ là gate, chưa có production manifests.
- Không có workflow CD, không có registry publish, không có Argo CD config, không có rollout/rollback automation *(đã có `publish.yml`, `cd-deploy.yml`, `deploy-digests.sh` ở HEAD ở mức static; vẫn chưa có Argo CD)*.
- Không có bằng chứng môi trường Dev/Staging/Production thực tế.

## 3) Mô hình môi trường (TO-BE đề xuất)

| Môi trường | Mục đích | Cách deploy (đề xuất) | Điều kiện vào | Ghi chú |
|---|---|---|---|---|
| Local/Dev | Dev/test tích hợp nhanh | Docker Compose + Minikube overlay/script hiện có | CI pass local/dev | AS-IS có nền tảng local |
| Staging | Pre-prod verification | GitHub Actions + K8s namespace/cluster staging (NEED VERIFICATION) | CI xanh + image scanned + migration plan | Cần hạ tầng xác nhận |
| Production | Phục vụ nghiệp vụ | GitHub Actions (manual approval) hoặc Argo CD (Phase 6) | Staging smoke pass + approval + change/release checklist | **Không auto deploy** |

## 4) Chiến lược release & artifact

### 4.1 Docker image
- Build từ source bằng Dockerfile chuẩn hóa (TO-BE). AS-IS Dockerfile copy JAR đã build sẵn.
- Image name đề xuất: `ghcr.io/<owner>/core-banking/<service>:<tag>`.
- Tagging:
  - `sha-<gitsha>` (immutable, bắt buộc)
  - `main` (mutable convenience, optional)
  - `vX.Y.Z` (release tag)
  - `pr-<n>` (không push hoặc push tạm với TTL policy, NEED VERIFICATION)
- **Không dùng `:ci` cho môi trường triển khai thật** (`:ci` chỉ là tag local/CI smoke hiện tại).
- **Đối chiếu HEAD (static):** `publish.yml` đã dùng `ghcr.io/<owner>/core-banking/...` với `packages: write` chỉ ở job publish và phát hành `image-digests.json` chứa `immutable_ref = image@sha256:<64 hex>`; chưa có publish run success runtime được xác nhận.

### 4.2 Registry (GHCR)
- Push bằng GitHub Actions + `GITHUB_TOKEN` OIDC/permissions phù hợp (`packages: write` chỉ job publish).
- Bật provenance/attestation (optional Phase 3+) và immutable tag policy theo quy định org.
- Lifecycle policy: giữ SHA/tag release; dọn PR tags cũ.

## 5) CD Pipeline stages (TO-BE)

> **Đối chiếu HEAD (static):** Stage 1 đã được implement trong `publish.yml` (trigger `workflow_run CI` trên `main` + `workflow_dispatch`, gate `CI_SHA`, 17 image, artifact `image-digests`). Stage 2 local đã có `cd-deploy.yml` + `deploy-digests.sh` (chỉ `workflow_dispatch`, chưa deploy digest thật). Stage 3 production **vẫn là TO-BE**, chưa có hạ tầng/approval được xác nhận.

### 5.1 Stage 1 — Build & Publish (sau CI xanh)
1. Trigger: merge `main` / release tag *(HEAD: `workflow_run CI completed` trên `main` + `workflow_dispatch`)*.
2. Build backend/frontend artifacts cần thiết.
3. Build Docker images (multi-arch chỉ khi cần).
4. Scan image (Trivy) — block theo policy.
5. Push image lên GHCR với SHA tag.
6. Ghi image digest vào release metadata/artifact.

### 5.2 Stage 2 — Deploy Development/Staging
1. Chọn image digest (không dùng floating tag ngoài môi trường dev).
2. Render/apply manifests/Helm/Kustomize overlay theo env (TO-BE; hiện chỉ có local overlay).
3. Chạy migration job (nếu service có migration và policy cho phép) **trước hoặc cùng rollout theo backward-compatible rule**.
4. Deploy rollout (K8s rolling update).
5. Health checks: `/actuator/health/liveness`, `/actuator/health/readiness`.
6. Smoke tests (API docs, auth flow giả lập, transfer happy-path trên test data).

### 5.3 Stage 3 — Production Promotion (manual approval)
1. Tạo release candidate (image digest + changelog + migration notes).
2. Approval gate (environment protection / reviewers).
3. Pre-deploy checklist: backup DB, rollback plan, monitoring dashboard, on-call.
4. Apply migration (backward-compatible only; no destructive auto).
5. Progressive rollout (rolling / canary nếu có hạ tầng; default rolling).
6. Post-deploy verification + monitoring window.
7. Tự động/ thủ công rollback nếu health/smoke fail.

## 6) Database migration strategy (banking-safe)

### 6.1 AS-IS issues
- Flyway runtime behavior không đồng nhất (một số enabled, một số disabled).
- Chỉ identity-service có flyway-maven-plugin config rõ ràng; còn lại chưa chuẩn hóa.
- Không có migration pipeline cho môi trường deploy.

### 6.2 TO-BE policy
- **Backward-compatible migrations only** cho rollout thông thường (expand/contract).
- Cấm tự động chạy: `clean`, `repair`, `undo`, drop destructive data operations.
- Mỗi migration phải có:
  - rollback/mitigation plan
  - compatibility note (app version cũ/mới)
  - test trên DB sạch + DB có dữ liệu mẫu giả (non-production)
- Tách phase:
  1. Expand schema (add nullable columns/indexes/tables)
  2. Deploy app tương thích
  3. Contract cleanup ở release sau (manual, có approval)
- Chạy migration bằng job riêng có audit log (Flyway/Jenkins/GHA job) với credentials migrator riêng; app runtime không dùng quyền DDL.

## 7) Rollback strategy

### 7.1 Application rollback
- Rollback bằng image digest/version trước đó (Kubernetes rollout undo/Argo rollback).
- **Đối chiếu HEAD (static):** `deploy/local/deploy-digests.sh` đã implement journal v2 (`active_tx`/`history`, `fcntl.flock`, atomic write) với `--rollback` / `--rollback-on-failure` khôi phục `previous_images`; `cd-deploy.yml` chỉ truyền `--rollback-on-failure` khi input `auto_rollback_on_failure=true` (mặc định `false`), deploy vẫn fail theo rollout. Mới chỉ verify static/offline + no-op rehearsal 16 Deployment; **chưa có rollback digest thật được xác nhận runtime**.
- Giữ N phiên bản image gần nhất.
- Không rollback DB destructive tự động.

### 7.2 Database rollback/mitigation
- Ưu tiên **forward-fix**.
- Nếu migration fail giữa chừng: dừng deploy, khóa rollout, đánh giá trạng thái schema, thực hiện runbook đã duyệt.
- Chỉ dùng restore/point-in-time recovery khi có phê duyệt và kịch bản sự cố rõ ràng.

## 8) Config & secrets theo môi trường
- Config non-secret: ConfigMap/values file theo env.
- Secrets: Kubernetes Secret/Eexternal Secret Store (TO-BE). Local có thể dùng script tạo secret từ `.env` (AS-IS), nhưng không dùng cho prod.
- Không hardcode secrets trong workflow YAML, manifests commit, Docker image, logs.
- OIDC/JWT/DB/Kafka/Mail secrets phải tách theo env và xoay vòng được.

## 9) Observability & deployment verification
- Bắt buộc health/readiness probes (đã có trong local manifests).
- Smoke post-deploy: health endpoints + 1-2 business-safe synthetic checks trên test data.
- Thu thập logs/metrics/traces (Prometheus/Grafana/OTel: NEED VERIFICATION hạ tầng thực tế).
- Alerting cho deploy fail, crashloop, readiness fail, migration fail.

## 10) Điều kiện chặn triển khai (go/no-go)
- CI required checks fail.
- Trivy/secret scan có finding nghiêm trọng chưa được chấp thuận.
- Chưa có image digest immutable.
- Chưa có approval cho staging/prod.
- Migration chưa được review/không backward-compatible.
- Thiếu backup/rollback plan cho production.

## 11) GAP/CD backlog cần đóng trước khi go-live
- Tạo production K8s overlay/manifests hoặc Helm chart chuẩn *(chưa có)*.
- Chuẩn hóa Dockerfile (multi-stage, build reproducible hơn) *(có 17 Dockerfile tại HEAD; multi-stage/reproducibility cần đánh giá riêng)*.
- Tạo Dockerfile/manifest cho `identity-provisioner` nếu cần deploy *(Dockerfile đã có tại HEAD; manifest deploy cần xác nhận)*.
- Thiết lập GHCR + image retention + signing/attestation (optional) *(publish workflow đã có static; GHCR availability runtime chưa xác nhận, cần `ghcr-pull`)*.
- Thiết lập GitHub Environments (dev/staging/prod) + reviewers/secrets *(Environment `local-minikube` đã khai báo trong `cd-deploy.yml`; dev/staging/prod chưa có)*.
- Viết runbook migration/rollback/incident *(đã có `docs/operations/runbooks/local-kubernetes.md` và các runbook liên quan; vẫn cần rehearsal digest thật)*.
- **Runtime chưa xác nhận tại HEAD:** CI `main` success → publish success/17 immutable digests → CD deploy digest thật → Pod `imageID` verification → rollback rehearsal digest thật.
