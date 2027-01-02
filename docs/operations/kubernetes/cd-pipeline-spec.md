# CD Pipeline Specification (TO-BE)

> **Trạng thái:** Phase 1 (R1/R3) và R2 Steps 1–5 đã implement/verify trong `publish.yml`, `cd-deploy.yml`, `deploy/local/deploy-digests.sh`, `.gitignore` và 2 docs CD; đã verify offline bằng stub `gh`/`kubectl` + diễn tập live có kiểm soát trên Minikube (rollback no-op 16 Deployment, không đổi image/pod, không đụng DB). Chưa chạy deploy digest thật qua runner (cần `ghcr-pull` + pod Ready). Mục 1–4 dưới đây là thiết kế nền, mục 3/5/7 phản ánh trạng thái implement hiện tại.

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
    HEALTH -->|fail| RB[Manual / opt-in auto rollback image\nkhôi phục previous_images từ journal v2\nKHÔNG đụng DB/migration]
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

**Luồng deploy cụ thể (Cách A, TO-BE — Phase 1 + R2 Steps 1–3):**
1. Publish job (`publish.yml`) lưu `image-digests.json` chứa `git_sha`, `ci_run_id` và `images[svc] = {image, tag, digest, immutable_ref, git_sha}` làm workflow artifact; `immutable_ref = image@sha256:<64 hex>`.
2. CD job (`cd-deploy.yml`) **restore deployment state** ngay sau checkout (local durable state nếu hợp lệ và `updated_at >= artifact`, ngược lại artifact `deployment-state` mới nhất từ tối đa 20 run CD trước; local corrupt → fail closed), rồi xác minh publish run `success` trên `main`, `artifact.git_sha == publish.headSha`, CI success cùng SHA, đủ 16 workload và đúng `immutable_ref` **trước mọi lệnh `kubectl`**; kiểm tra `ghcr-pull` tồn tại (không tạo secret trong CD).
3. `deploy/local/deploy-digests.sh` chụp **live image** của đủ 16 Deployment, ghi checkpoint `active_tx` (schema v2, `fcntl.flock` + atomic write) **trước** lệnh mutate đầu tiên, rồi cập nhật từng Deployment theo `immutable_ref`: `kubectl set image deployment/<svc> <svc>=<immutable_ref> -n core-banking`; lưu status `PENDING → IMAGE_SET → READY / FAILED` sau từng workload.
4. `kubectl rollout status deployment/<svc> -n core-banking --timeout=300s`; sau đó `k8s-smoke.sh --require-immutable` kiểm tra 16 workload vẫn giữ immutable digest + health/metrics.
5. **Upload artifact `deployment-state`** với `if: always()` (retention 90d) và ghi `tx_id`/status/lỗi rollback vào audit summary; state bền vững mặc định `${XDG_STATE_HOME:-$HOME/.local/state}/core-banking-cd/deployments-state.json` (ngoài `$GITHUB_WORKSPACE` để `actions/checkout clean: true` không xoá), override bằng `CD_STATE_FILE`/`--state-file`; **không** tự commit vào Git.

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
- **Approval gate** trước: (1) publish GHCR public/private change, (2) deploy lên namespace public, (3) chạy migration Job có thay đổi schema, (4) bất kỳ thao tác destructive/rollback DB. Chi tiết tại [`database-migration-strategy.md`](../database/database-migration-strategy.md).
- **Journal & deterministic rollback (R2):**
  - State v2 (`active_tx` + `history` 20 tx gần nhất) lưu `tx_id`, `status`, `namespace`, `cd_run_id`, `actor`, `publish_run_id`, `ci_run_id`, `git_sha`, `previous_images`, `target_images`, `workloads[svc]` và `rollback.errors`; ghi atomic dưới `fcntl.flock`, **không chứa secret**.
  - `previous_images` được chụp **từ cluster** trước `kubectl set image` đầu tiên → rollback dùng `previous_images` của **chính tx thất bại** qua `deploy-digests.sh --rollback --tx-id <tx_id> [--state-file <path>]`; sửa lỗi off-by-one của state `previous` cũ (vốn khôi phục nhầm thế hệ N−1 khi deploy N+1 fail sau N thành công) và khôi phục đúng `:ci` lúc bootstrap. Không có `--tx-id` → rollback tx thành công gần nhất trong `history`.
  - Rollback best-effort, tiếp tục qua lỗi từng workload; nếu còn lỗi thì ghi `active_tx=ROLLBACK_FAILED` + danh sách lỗi và **chặn deploy mới** cho tới khi chạy lại `--rollback` thành công (tránh trạng thái mixed).
  - **Gated auto rollback image:** input `workflow_dispatch.auto_rollback_on_failure` mặc định `false`; chỉ khi `true` mới truyền `--rollback-on-failure`. Deploy step vẫn exit non-zero khi rollout fail để run báo failure. Không có migration/DB nào được tự chạy trong luồng này; chỉ an toàn khi migration backward-compatible (expand/contract).
- **Không auto rollback DB**: không `flyway undo`, không `DROP`/`TRUNCATE` tự động; recovery bằng backup/PITR theo runbook có người duyệt.

## 6) Responsibilities
| Thành phần | Trách nhiệm |
|---|---|
| GitHub Actions CI | Chạy test/scan, tạo artifact build |
| Publish job | Push immutable SHA/digest lên GHCR, phát hành `image-digests.json` |
| Environment `local-minikube` | Kiểm soát reviewer + secrets cho CD |
| Self-hosted runner | Restore/journal state bền vững, thực thi deploy, rollout status, smoke, upload artifact `deployment-state` |
| Kubernetes RBAC | Giới hạn quyền CD ServiceAccount theo namespace (`deployments get/list/patch/update` đủ cho deploy + rollback) |
| Developer | Duyệt thay đổi hạ tầng, approval deploy, quyết định `auto_rollback_on_failure`, xử lý sự cố |

## 7) Risks & Checklist
| Rủi ro | Giảm thiểu |
|---|---|
| Runner bị lạm dụng để đọc secret/cluster | Environment protection, không chạy fork PR, RBAC tối thiểu, ephemeral runner |
| Deploy nhầm image do cache local | Dùng digest + verify `kubectl get pods -o jsonpath='{...imageID}'` |
| Không có smoke sau deploy | Bắt buộc rollout status + health + smoke (backend và public hostname) |
| CD job chạy song song ghi đè deployment | `concurrency: group: local-minikube-deploy, cancel-in-progress: false` + `fcntl.flock` trên state file |
| `actions/checkout` (`clean: true`) xoá state trong workspace | State v2 ngoài workspace + artifact `deployment-state` (`if: always()`, 90d) |
| Rollback nhầm thế hệ (off-by-one) / bootstrap `:ci` | `previous_images` chụp live của chính tx trước mutate, không dùng `state.previous` cũ |
| Rollback dở dang để lại trạng thái mixed | Best-effort + `ROLLBACK_FAILED` giữ `active_tx`, chặn deploy mới |
| Secret trong log | Mask, không echo token, gitleaks + Secret scanning; state v2 không lưu secret |

**Acceptance Criteria**
- [x] CI, Publish, CD là 3 workflow/job tách biệt với runner và permissions riêng.
- [ ] CD deploy thành công image `@sha256:` từ GHCR vào Minikube bằng `imagePullSecrets` (cần `ghcr-pull` + GHCR access).
- [ ] Không có inbound port mở vào máy Developer; không chạy PR từ fork trên self-hosted runner.
- [ ] Rollback về digest trước đó thành công trong < 5 phút (không đổi DB) — đã verify offline 20/20 + 10/10 + 7/7 + 9/9 và live rehearsal no-op 16/16; **chưa thử với digest thật**.
- [x] Mọi deploy có audit trail offline-verified: run ID, actor, `tx_id`, digest, status từng workload, kết quả rollout/smoke.
