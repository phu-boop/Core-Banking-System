# CD Pipeline Specification (TO-BE)

> **Trạng thái:** DESIGN (read-only). Chưa tạo workflow YAML, không cấu hình runner, không deploy.

## 1) AS-IS evidence
- `.github/workflows/ci.yml`: **chỉ CI** trên `ubuntu-latest` (`secret-scan` gitleaks, 10 service jobs riêng, `workspace-verify` build toàn reactor + vòng lặp build Docker `:ci` + `.github/scripts/workspace-smoke.sh`).
- **Không có** workflow nào push GHCR, gọi `kubectl`, deploy Kubernetes, hay quản lý secret deploy.
- GitHub-hosted runner **không thể kết nối trực tiếp tới Minikube/Docker daemon trên máy Developer** (mạng riêng, không public K8s API).
- `deploy/local/setup-minikube-local.sh`: deploy thủ công tại máy Developer bằng `minikube image load` + `kubectl apply -k`.

## 2) Nguyên tắc tách biệt (CI / Publish / CD)

```mermaid
flowchart TD
    PR[Pull Request] --> CI[STAGE 1: CI\ngithub-hosted\ncheckout → gitleaks → mvn verify\nfrontend lint/typecheck/test/build\nTrivy fs]
    CI -->|pass| MAIN[Push main / Release tag]
    MAIN --> PUB[STAGE 2: IMAGE PUBLISH\ngithub-hosted\nbuildx + Trivy image\n→ GHCR sha-SHA + digest\n→ upload image-digests.json]
    PUB --> GATE{GitHub Environment\nlocal-minikube\nrequired reviewers?}
    GATE -->|approved / workflow_dispatch| CD[STAGE 3: CD DEPLOY\nself-hosted runner\nlabel: self-hosted,local-k8s\nkubectl + GHCR pull]
    CD --> MIG{DB migration\ncó script mới?}
    MIG -->|có| MIGJOB[Pre-deploy Migration Job\nrequires manual approval]
    MIG -->|không| ROLL[Deploy digest\nkubectl set image / apply]
    MIGJOB -->|pass| ROLL
    ROLL --> HEALTH[Rollout status + readiness\n+ cluster smoke]
    HEALTH -->|fail| RB[Manual / gated rollback\nrollout undo + digest trước đó]
    HEALTH -->|pass| TUNNEL[Smoke public HTTPS\nqua Cloudflare Tunnel]
```

| Stage | Runner | Trigger | Quyền tối thiểu | Không được làm |
|---|---|---|---|---|
| 1. CI | `ubuntu-latest` | `pull_request`, `push main` | `contents: read` | Không đọc secret prod/tunnel, không push image, không chạm cluster |
| 2. Publish | `ubuntu-latest` | `push main` / `release` sau CI pass | `contents: read`, `packages: write` | Không deploy; không push nếu Trivy fail |
| 3. CD Deploy | **self-hosted** trên máy Developer | `workflow_dispatch` / sau Publish + Environment gate | `GITHUB_TOKEN` read; secrets: `GHCR_PULL_TOKEN`, `CLOUDFLARE_TUNNEL_TOKEN` (nếu Phase 5) | **Không chạy workflow từ PR/fork**; không auto destructive migration |

## 3) Cách GitHub Actions triển khai tới local cluster

**Vấn đề:** GitHub-hosted runner ở ngoài Internet không thấy Minikube trên máy Developer. Có 3 cách thực tế:

| Cách | Cơ chế | Đánh giá |
|---|---|---|
| **A. Self-hosted runner trên máy Developer (khuyến nghị)** | Runner cài trên host chạy Minikube, có `kubectl` + Docker + context Minikube; CD job chạy trực tiếp tại host | **Đơn giản nhất**, không mở inbound port, không thêm component trong cluster; cần hardening (mục 4) |
| B. GitHub-hosted runner → expose K8s API/public tunnel | Mở API/SSH từ Internet vào máy local | **Không chấp nhận**: mở inbound attack surface trên máy Developer |
| C. Pull-based agent trong cluster (Argo CD / Flux) | Cluster chủ động pull desired state từ Git/GHCR | Hợp GitOps khi quy mô lớn; nặng hơn cho local dev (xem mục 4) |

**Luồng deploy cụ thể (Cách A, TO-BE):**
1. Publish job lưu `image-digests.json` (`{"account-service":"ghcr.io/<owner>/account-service@sha256:..."}`) làm workflow artifact.
2. CD job trên self-hosted runner tải artifact, xác minh chữ ký/nguồn artifact (từ cùng run ID), lấy `GHCR_PULL_TOKEN` từ GitHub Secret để `kubectl create secret docker-registry ghcr-pull ...` (mask output).
3. Áp dụng `imagePullSecrets` + namespace (một lần ở Phase 1/3), sau đó cập nhật từng Deployment theo digest: `kubectl set image deployment/<svc> <svc>=<digest> -n core-banking` (hoặc render kustomize với hình ảnh bất biến).
4. `kubectl rollout status deployment/<svc> -n core-banking --timeout=...`; kiểm tra `/actuator/health/readiness`.
5. Smoke test nội bộ (`kubectl port-forward` hoặc curl qua ClusterIP từ pod debug) và (Phase 5) smoke qua public hostname.
6. Ghi digest đã deploy vào `deployments-state.json` (artifact/run summary) làm điểm rollback; **không** tự commit vào Git nếu chưa duyệt cơ chế GitOps write token.

## 4) Self-hosted runner vs Argo CD GitOps

| Tiêu chí | **Self-hosted runner (khuyến nghị giai đoạn này)** | **Argo CD GitOps (tùy chọn Phase 7)** |
|---|---|---|
| Thành phần mới | 1 runner process/container trên host | Argo CD CRDs + controllers (repo-server, application-controller, server) trong cluster |
| Tài nguyên local | ~nhẹ (tùy số job đồng thời) | Thêm đáng kể RAM/CPU vào cluster đã chật (xem resource-optimization) |
| Độ phức tạp vận hành | Thấp: lệnh `kubectl` quen thuộc | Trung bình: App-of-Apps, sync policy, RBAC, drift, image updater |
| Khả năng audit/rollback | Digest artifact + rollout undo | Desired state trong Git + sync history + rollback UI |
| Bảo mật | Runner có kubeconfig + GITHUB_TOKEN → **cần cô lập chặt** | Argo CD có quyền cluster; không cần runner trên host cho deploy |
| Phù hợp local单人 demo | **Rất phù hợp** | Thừa cho 1 cluster local |

**Quyết định đề xuất:** **Dùng self-hosted runner cho Phase 6; CHƯA triển khai Argo CD.** Chỉ cân nhắc Argo CD nếu Developer có nhiều môi trường/cluster, cần drift detection tự động, hoặc chấp nhận chi phí tài nguyên & vận hành.

### Hardening bắt buộc nếu dùng self-hosted runner
- **Không** cho phép chạy workflow `pull_request` từ fork/public contributor trên runner này; dùng label riêng `self-hosted,local-k8s` + branch protection + required reviewers trên Environment `local-minikube`.
- Chạy runner trong container/user riêng, **không** dùng `sudo`, không mount Docker socket nếu không cần; cấp kubeconfig với **ServiceAccount/RBAC tối thiểu** (chỉ `get/patch/update` Deployment, `create/get` Job/Secret trong namespace `core-banking`), không cluster-admin.
- GITHUB_TOKEN mặc định `contents: read`; secret chỉ bật cho Environment được bảo vệ; bật mask secrets, không `set -x` khi chạm token; dọn `~/.docker/config.json` sau job.
- Runner **ephemeral** (mỗi job tạo container mới, xoá sau job) nếu khả thi; cập nhật runner thường xuyên; không lưu artifact chứa secret.
- Audit log: lưu run ID + digest + actor trong GitHub Actions summary.

## 5) Migration, rollback & approval gates
- **Approval gate** trước: (1) publish GHCR public/private change, (2) deploy lên namespace public, (3) chạy migration Job có thay đổi schema, (4) bất kỳ thao tác destructive/rollback DB. Chi tiết tại [`database-migration-strategy.md`](./database-migration-strategy.md).
- **Application rollback**: `kubectl rollout undo deployment/<svc>` hoặc redeploy digest trước đó từ `deployments-state.json`; chỉ an toàn khi migration backward-compatible (expand/contract).
- **Không auto rollback DB**: không `flyway undo`, không `DROP`/`TRUNCATE` tự động; recovery bằng backup/PITR theo runbook có người duyệt.

## 6) Responsibilities
| Thành phần | Trách nhiệm |
|---|---|
| GitHub Actions CI | Chạy test/scan, tạo artifact build |
| Publish job | Push immutable SHA/digest lên GHCR, phát hành `image-digests.json` |
| Environment `local-minikube` | Kiểm soát reviewer + secrets cho CD |
| Self-hosted runner | Thực thi deploy, rollout status, smoke, ghi state |
| Kubernetes RBAC | Giới hạn quyền CD ServiceAccount theo namespace |
| Developer | Duyệt thay đổi hạ tầng, approval deploy, xử lý sự cố |

## 7) Risks & Checklist
| Rủi ro | Giảm thiểu |
|---|---|
| Runner bị lạm dụng để đọc secret/cluster | Environment protection, không chạy fork PR, RBAC tối thiểu, ephemeral runner |
| Deploy nhầm image do cache local | Dùng digest + verify `kubectl get pods -o jsonpath='{...imageID}'` |
| Không có smoke sau deploy | Bắt buộc rollout status + health + smoke (backend và public hostname) |
| CD job chạy song song ghi đè deployment | `concurrency: group: local-minikube-deploy, cancel-in-progress: false` |
| Secret trong log | Mask, không echo token, gitleaks + Secret scanning |

**Acceptance Criteria**
- [ ] CI, Publish, CD là 3 workflow/job tách biệt với runner và permissions riêng.
- [ ] CD deploy thành công image `@sha256:` từ GHCR vào Minikube bằng `imagePullSecrets`.
- [ ] Không có inbound port mở vào máy Developer; không chạy PR từ fork trên self-hosted runner.
- [ ] Rollback về digest trước đó thành công trong < 5 phút (không đổi DB).
- [ ] Mọi deploy có audit trail: run ID, actor, digest, kết quả rollout/smoke.
