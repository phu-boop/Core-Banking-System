# Implementation Roadmap — CI/CD (Core-Banking-System)

## 1) Mục tiêu roadmap
- Triển khai CI/CD theo từng phase, giảm rủi ro cho hệ thống banking.
- Ưu tiên **CI đầy đủ + quality/security gates** trước khi làm CD tự động.
- Mỗi phase có deliverable, checklist, acceptance criteria để team/AI Agent khác thực hiện.

## 2) Preconditions (trước khi implement)
- Xác nhận owner tiếp nhận: DevOps/Platform + Backend + Frontend + DBA (NEED VERIFICATION).
- Không thay đổi business logic khi đang làm CI/CD.
- Không dùng dữ liệu khách hàng thật cho CI.
- Không chạy migration destructive tự động.
- Có quyết định về môi trường thực tế và registry/K8s production (xem Phase 3-5).

## 3) Lộ trình tổng quan

| Phase | Mục tiêu | Rủi ro giảm | Effort ước lượng |
|---|---|---|---:|
| Phase 1 | CI nền tảng (build/test/lint) đầy đủ cho backend+frontend | Cao | M |
| Phase 2 | Security/quality gates (scan, coverage/reporting, hardening) | Cao | M |
| Phase 3 | Containerization chuẩn + publish image lên GHCR | Trung bình | M |
| Phase 4 | CD Dev/Staging (controlled) + smoke + migration policy | Cao | L |
| Phase 5 | Production release (manual approval, rollback, audit) | Rất cao | L |
| Phase 6 | Tối ưu (GitOps/Argo CD, caching nâng cao, parallelization) | Trung bình | M/L |

> Effort: S/M/L là ước lượng tương đối, chưa quy đổi man-day vì phụ thuộc hạ tầng và quyết định tổ chức (NEED VERIFICATION).

## 4) Phase details

### Phase 1 — CI Foundation (ưu tiên cao nhất)
**Mục tiêu:** mọi PR đều được kiểm tra tự động tối thiểu nhưng đầy đủ.

**Scope triển khai**
- Refactor `.github/workflows/ci.yml` theo pipeline spec (giữ gitleaks).
- Bổ sung backend CI coverage cho `audit-service`, `reporting-service`, `identity-provisioner` (và `tools/identity-provisioner-cli` nếu cần).
- Chuẩn hóa rule: đổi shared build/contract => chạy full backend verify.
- Thêm frontend CI (npm cache, lint/typecheck/test/build cho 3 apps + packages).
- Tách `workspace-verify` (test) khỏi container build job (build-only).
- Upload test reports/artifacts cơ bản.

**Checklist**
- [ ] Tạo/điều chỉnh workflow CI (không đụng business source).
- [ ] Matrix backend đầy đủ services trong reactor.
- [ ] Matrix frontend cho `internet-banking`, `admin-portal`, `teller-portal`.
- [ ] `npm ci` dùng `frontend/package-lock.json`.
- [ ] Job summary hiển thị backend + frontend.
- [ ] Cập nhật docs CI nếu tên job/check đổi.

**Acceptance criteria**
- PR chạm backend service bất kỳ đều kích hoạt CI tương ứng.
- PR chạm `frontend/**` đều chạy lint/typecheck/test/build liên quan.
- Thiếu job cho audit/reporting/identity-provisioner được khắc phục.
- CI fail khi test/lint/typecheck/build fail.

### Phase 2 — Security & Quality Hardening
**Mục tiêu:** tăng chất lượng và giảm rủi ro supply chain.

**Scope triển khai**
- Pin GitHub Actions theo SHA.
- Thêm Trivy FS scan (repo) và image scan (image build).
- Thêm dependency review/Dependabot (nếu bật trên GitHub).
- Thêm IaC scan cơ bản cho Dockerfile/K8s manifests (Trivy config/kubeconform).
- Thiết lập baseline coverage/report (JaCoCo) trước khi đặt threshold blocking.
- (Optional) SonarCloud/SonarQube + CodeQL.

**Checklist**
- [ ] Action SHA pinning hoàn tất.
- [ ] Trivy reports xuất ra artifact/SARIF.
- [ ] Severity policy được duyệt (block Critical/High).
- [ ] CODEOWNERS + SECURITY policy + Dependabot config (nếu được duyệt).
- [ ] Không lộ secrets trong logs.

**Acceptance criteria**
- Secret scan + SCA + image scan chạy tự động.
- Có policy rõ ràng cho việc block/exception.
- Không có long-lived secret mới thêm vào workflow.

### Phase 3 — Containerization & Registry (GHCR)
**Mục tiêu:** tạo artifact triển khai chuẩn, immutable.

**Scope triển khai**
- Chuẩn hóa Dockerfile backend (ưu tiên multi-stage build từ source; tránh copy JAR từ máy dev/runner state không minh bạch).
- Quyết định xử lý `identity-provisioner` (bổ sung Dockerfile/K8s hay loại khỏi deployment scope).
- Chuẩn hóa frontend deployment packaging (Dockerfile cho app cần deploy hoặc quyết định nền tảng khác).
- Thêm workflow build/push image lên GHCR khi merge main/tag.
- Tag image theo `sha-<gitsha>` + semver/tag release; lưu digest.

**Checklist**
- [ ] Naming convention image được duyệt.
- [ ] GHCR permissions/OIDC cấu hình.
- [ ] Buildx cache bật.
- [ ] Trivy image scan pass trước push.
- [ ] Image metadata/digest được lưu.

**Acceptance criteria**
- Mỗi service deployable có image immutable trên GHCR.
- Có thể truy vết image -> commit SHA -> workflow run.
- Không dùng `:ci` cho staging/prod.

### Phase 4 — CD cho Dev/Staging (Controlled)
**Mục tiêu:** tự động hóa triển khai an toàn tới môi trường non-prod.

**Scope triển khai**
- Tạo GitHub Environments (`dev`, `staging`) + secrets/vars.
- Tạo deploy workflow (manual dispatch hoặc auto từ main cho dev).
- Dùng K8s manifests/overlay cho staging (tạo mới; không dùng local overlay làm production).
- Thêm smoke tests post-deploy (health + synthetic checks bằng test data).
- Chuẩn hóa migration job (Flyway migrate/validate) với quyền migrator tách biệt.

**Checklist**
- [ ] Staging overlay/manifests sẵn sàng.
- [ ] Secret store/secret injection cơ chế được chọn.
- [ ] Migration runbook + rollback runbook.
- [ ] Smoke tests tự động sau deploy.
- [ ] Alert/notification cho deploy fail.

**Acceptance criteria**
- Deploy staging chạy được end-to-end từ image GHCR.
- Có health checks và smoke pass/fail rõ ràng.
- Migration chạy có kiểm soát, không destructive.

### Phase 5 — Production Release
**Mục tiêu:** phát hành production an toàn, có approval và rollback.

**Scope triển khai**
- Tạo production overlay (sau khi gate trong `deploy/kubernetes/production/README.md` được duyệt).
- Environment `production` với required reviewers.
- Release checklist (backup, window, owner, rollback).
- Canary/rolling rollout theo khả năng hạ tầng.
- Post-deploy monitoring window + incident/rollback procedure.

**Checklist**
- [ ] Branch protection + required checks hoàn tất.
- [ ] Production secrets/store + TLS/ingress + network policy sẵn sàng.
- [ ] DB backup/restore procedure được kiểm tra.
- [ ] Manual approval bắt buộc.
- [ ] Runbook on-call.

**Acceptance criteria**
- Không có đường deploy prod tự động không approval.
- Có thể rollback app về image digest trước đó.
- Có audit trail đầy đủ cho release.

### Phase 6 — Optimization (sau khi ổn định)
**Mục tiêu:** giảm lead time và tăng độ tin cậy vận hành.

**Scope đề xuất**
- Path-based selective build/test nâng cao + dependency graph.
- Reusable workflows / composite actions.
- GitOps với Argo CD (khi có K8s production/staging chính thức).
- Progressive delivery (canary/blue-green) nếu nền tảng hỗ trợ.
- SBOM + signing/attestation + policy enforcement.

**Acceptance criteria**
- Thời gian CI giảm nhưng không giảm coverage bắt buộc.
- Drift detection/audit triển khai GitOps (nếu chọn Argo CD).
- Quy trình release lặp lại được, ít thao tác tay.

## 5) Rủi ro & biện pháp

| Rủi ro | Ảnh hưởng | Biện pháp |
|---|---|---|
| CI thiếu coverage (frontend/audit/reporting/identity-provisioner) | Lỗi lọt PR | Phase 1 bổ sung matrix đầy đủ |
| Full reactor chạy lâu | Dev chậm | Giữ full gate ban đầu, tối ưu bằng path filter Phase 6 |
| Migration không đồng nhất | Lỗi deploy/schema drift | Chuẩn hóa Flyway policy + migration job + review checklist |
| Secrets lộ trong CI/K8s | Sự cố bảo mật nghiêm trọng | Gitleaks + secret manager + masking + least privilege |
| Chưa có prod infra/overlay | Không thể CD prod an toàn | Dừng ở design/gate; hoàn tất quyết định hạ tầng trước Phase 5 |
| Dockerfile copy JAR prebuilt | Artifact kém truy vết | Chuyển multi-stage build + image digest/SBOM |

## 6) Câu hỏi cần Developer/Tech Lead xác nhận
1. Môi trường thực tế: chỉ local hay đã có dev/staging/prod?
2. Registry dùng GHCR hay registry khác? naming convention?
3. `identity-provisioner` có phải service deploy runtime không (cần Dockerfile/K8s/CD)?
4. Frontend deploy bằng container/K8s hay nền tảng khác?
5. Ai là owner phê duyệt deploy staging/prod?
6. Chính sách migration DB: ai chạy, cửa sổ chạy, quy trình rollback/forward-fix?
7. Quality gate tối thiểu: mức coverage? mức severity scan được phép exception?
8. Có cần Sonar/CodeQL/Argo CD ở giai đoạn 1-2 không?

## 7) Definition of Done cho phase tài liệu (phase hiện tại)
- [x] Có bộ tài liệu CI/CD trong `docs/operations/ci-cd/`.
- [x] Có audit AS-IS dựa trên evidence repo.
- [x] Có đề xuất TO-BE + GAP + UNKNOWN/NEED VERIFICATION.
- [x] Có roadmap triển khai theo phase.
- [x] Không thay đổi source/config/runtime/deployment thực thi.
