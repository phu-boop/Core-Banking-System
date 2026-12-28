# CD Pipeline Spec (TO-BE)

## 1) Mục tiêu
- Chuẩn hóa đường đi từ artifact đã qua CI -> deploy có kiểm soát theo môi trường.
- Đảm bảo an toàn cho banking: approval, rollback, migration kiểm soát, không leak secrets.
- Phù hợp thực tế repo: có Docker/K8s local manifests nhưng **chưa có production overlay/CD**.

## 2) Trạng thái hiện tại (AS-IS)
- Có Dockerfile cho 13 services; không có Dockerfile cho `identity-provisioner`.
- Có K8s local overlay (`deploy/kubernetes/local/*`) và script `deploy/local/setup-minikube-local.sh`.
- `deploy/kubernetes/production/README.md` chỉ là gate, chưa có production manifests.
- Không có workflow CD, không có registry publish, không có Argo CD config, không có rollout/rollback automation.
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

### 4.2 Registry (GHCR)
- Push bằng GitHub Actions + `GITHUB_TOKEN` OIDC/permissions phù hợp (`packages: write` chỉ job publish).
- Bật provenance/attestation (optional Phase 3+) và immutable tag policy theo quy định org.
- Lifecycle policy: giữ SHA/tag release; dọn PR tags cũ.

## 5) CD Pipeline stages (TO-BE)

### 5.1 Stage 1 — Build & Publish (sau CI xanh)
1. Trigger: merge `main` / release tag.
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
- Tạo production K8s overlay/manifests hoặc Helm chart chuẩn.
- Chuẩn hóa Dockerfile (multi-stage, build reproducible hơn).
- Tạo Dockerfile/manifest cho `identity-provisioner` nếu cần deploy.
- Thiết lập GHCR + image retention + signing/attestation (optional).
- Thiết lập GitHub Environments (dev/staging/prod) + reviewers/secrets.
- Viết runbook migration/rollback/incident.
