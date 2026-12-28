# Operations Runbook — Local Kubernetes CD (TO-BE)

> **Trạng thái:** DESIGN + script hỗ trợ (read-only trên cluster). Chưa chạy deploy/restore thật.
> **Nguyên tắc:** mọi thao tác có tác động (deploy, chạy migration, restore DB, rotate secret) đều cần Developer xác nhận; **không auto destructive rollback**.

## 1) Thành phần vận hành đã có trong repo
| Script / file | Mục đích | Tác động |
|---|---|---|
| `deploy/local/setup-minikube-local.sh` | Khởi tạo Compose infra, Minikube, namespace `core-banking`, 16 Secret, build/load `:ci`, `kubectl apply -k` | Có tác động lên local |
| `deploy/local/deploy-digests.sh <image-digests.json>` | Deploy immutable GHCR digest + lưu `deployments-state.json` | Có tác động; **không** tự rollback |
| `deploy/local/deploy-digests.sh --rollback` | Khôi phục image về `previous` từ state file | Có tác động (app only, **không đụng DB**) |
| `deploy/local/k8s-smoke.sh [--require-immutable]` | Kiểm tra Deployment + health actuator + `jvm.memory.used` | Read-only |
| `deploy/local/k8s-status.sh` | Pods Ready, OOMKilled/CrashLoopBackOff, `kubectl top`, events | Read-only |
| `deploy/local/backup-postgres.sh` | `pg_dump` `core_banking` + `keycloak` ra `~/.core-banking-backups/<timestamp>/` | Chỉ dump, **không restore** |
| `deploy/local/check-oidc-alignment.sh` | So sánh `KC_HOSTNAME`, issuer backend/frontend, realm clients, `LOCAL_DEV_ALLOW_HTTP` | Read-only |
| `deploy/local/render-oidc-config.sh <https-origin> [out-dir]` | Render bộ config OIDC đồng nhất + client mẫu (chỉ ghi file local) | Không apply |
| `deploy/local/check-tunnel-scope.sh` | Kiểm tra allowlist Tunnel/NetworkPolicy, chặn wildcard & infra | Read-only |
| `deploy/local/run-migration.sh <svc> --confirmed` | Flyway Job tường minh (cần `MIGRATION_APPROVER` + backup < 24h) | Có tác động DDL; **không** `flyway undo` |
| `.github/workflows/ci.yml` / `publish.yml` / `cd-deploy.yml` | CI → GHCR publish (Trivy gate) → CD (self-hosted, Environment gate) | CI/publish tự, CD có approval |

## 2) Kiểm tra sức khỏe định kỳ
```bash
bash deploy/local/k8s-status.sh
bash deploy/local/k8s-smoke.sh --require-immutable   # sau khi đã chuyển sang digest
```
Theo dõi: `kubectl top pods -n core-banking`, `/actuator/metrics/jvm.memory.used`, `kubectl describe pod` khi có `OOMKilled`, p95/p99 latency của luồng giao dịch. Ngưỡng tài nguyên xem [`resource-optimization.md`](./resource-optimization.md).

## 3) Quy trình deploy bình thường (đã có digest)
1. Chạy `publish.yml` (tự sau CI success trên `main` hoặc `workflow_dispatch`) → tải artifact `image-digests.json`.
2. **Backup DB** trước khi deploy có migration: `bash deploy/local/backup-postgres.sh`.
3. Nếu có SQL migration mới: chạy **Migration Job tường minh** với `<svc>_service_migrator`:
   ```bash
   MIGRATION_APPROVER="<ten nguoi duyet>" bash deploy/local/run-migration.sh <service> --confirmed
   ```
   Script tự kiểm tra backup mới (<24h), tồn tại `<svc>-service-migrator-credentials`, tạo Job Flyway 11 pinned không chứa password trong args/manifest, ghi `deploy/local/migrations-history.jsonl`. Job fail → **dừng**, không deploy app (xem [`database-migration-strategy.md`](./database-migration-strategy.md)). Migration destructive cần approval riêng.
4. Kích hoạt `cd-deploy.yml` (Environment `local-minikube` có required reviewers) hoặc chạy tay `bash deploy/local/deploy-digests.sh <image-digests.json>`.
5. `bash deploy/local/k8s-smoke.sh --require-immutable` + kiểm tra public hostname (nếu Phase 5 đã bật).

## 4) Rollback ứng dụng (không đụng DB)
```bash
bash deploy/local/deploy-digests.sh --rollback
bash deploy/local/k8s-status.sh
bash deploy/local/k8s-smoke.sh
```
- Chỉ khôi phục `spec.template.spec.containers[0].image` về `previous` trong `deploy/local/deployments-state.json`.
- **Không** chạy `flyway undo`, `DROP`, `TRUNCATE` hay restore DB tự động.
- Nếu migration đã áp dụng và app cũ không tương thích → **fix-forward** bằng migration backward-compatible mới, có approval.

## 5) Khôi phục DB (THỦ CÔNG, có approval)
1. Dừng CD / không nhận traffic ghi mới vào service bị ảnh hưởng.
2. Xác định điểm khôi phục từ `~/.core-banking-backups/<timestamp>/manifest.json`.
3. **Không** `docker compose down -v` (xoá `postgres-data`); nếu cần restore toàn cụm, tách volume cũ sang thư mục lưu trữ trước.
4. Restore sang **DB tạm** để kiểm tra trước, sau đó mới áp dụng vào DB chính với lệnh `pg_restore` có `--clean` **chỉ khi được duyệt** (lệnh này phá huỷ dữ liệu hiện tại).
5. Chạy `flyway validate` + smoke đọc/ghi; ghi biên bản thời điểm, người duyệt, dữ liệu có thể mất.

## 6) Xử lý sự cố thường gặp
| Triệu chứng | Kiểm tra | Hướng xử lý (có xác nhận) |
|---|---|---|
| `CreateContainerConfigError` | `kubectl describe pod -n core-banking` | Thiếu Secret → chạy lại `setup-minikube-local.sh` (không commit secret) |
| `ImagePullBackOff` | `kubectl describe pod`, `kubectl get secret ghcr-pull -n core-banking` | Kiểm tra `GHCR_PULL_TOKEN`/`GHCR_OWNER`, hạn token, tag/digest tồn tại trên GHCR |
| `OOMKilled` | `kubectl describe pod`, `kubectl top pods`, `/actuator/metrics/jvm.memory.used` | Tăng memory limit hoặc giảm `MaxRAMPercentage`; cân nhắc scale-down service không dùng |
| Startup > 120s | `startupProbe.failureThreshold: 24` (5s) | Tăng CPU request hoặc nới startupProbe sau benchmark |
| Kafka không kết nối | `kafka:9094` → `host.minikube.internal:9094` | Kiểm tra Compose listener `EXTERNAL_HOST` + port publish, `docker compose up -d` recreate Kafka |
| OIDC redirect loop / `InvalidSecureUrlError` | `AUTH_URL`, `AUTH_KEYCLOAK_ISSUER`, `KC_HOSTNAME`, `redirectUris` | Đồng bộ HTTPS public theo quyết định D7; không public Keycloak Admin Console |
| Pod không Ready sau deploy | `k8s-status.sh`, `k8s-smoke.sh` | `deploy-digests.sh --rollback` (app only) sau khi xác nhận không liên quan DB |

## 7) Xoay vòng secret & hardening
- `GHCR_PULL_TOKEN` (PAT `read:packages`), `CLOUDFLARE_TUNNEL_TOKEN`: lưu trong GitHub/K8s Secret, **không** Git/image/log; rotate định kỳ và ngay khi nghi ngờ lộ; cập nhật lại `ghcr-pull`/`cloudflare-tunnel-token` rồi `kubectl rollout restart`.
- Rà soát `LOCAL_DEV_ALLOW_HTTP=true` trong `runtime-config.yaml` trước khi public HTTPS.
- Không mở inbound port trên host; `cloudflared` chỉ outbound 7844/443.
- Không commit `deploy/local/.env`, `deployments-state.json` chứa lịch sử digest (ok nếu không có secret), hay `~/.core-banking-backups`.

## 7b) Căn chỉnh OIDC khi public (D7/D10)
Mọi giá trị sau **phải đổi cùng lúc**; đổi một mình sẽ gãy login hoặc bị backend từ chối JWT:
1. `KC_HOSTNAME` trong `deploy/local/docker-compose.yml` (mặc định vẫn `http://localhost:8180`).
2. `KEYCLOAK_ISSUER_URI`, `KEYCLOAK_JWK_SET_URI`, `KEYCLOAK_TOKEN_URI` trong `core-banking-runtime` → issuer mới phải khớp `iss` trong JWT mà backend xác thực.
3. `AUTH_KEYCLOAK_ISSUER` trong `core-banking-frontend` + `AUTH_URL` của 3 Deployment frontend (bắt buộc HTTPS khi `NODE_ENV=production` do `validateSecureUrl`).
4. Realm `core-banking`: `redirectUris`, `webOrigins`, `post.logout.redirect.uris` của `core-banking-web` + tạo mới `core-banking-admin`, `core-banking-teller` (PKCE S256).
5. `LOCAL_DEV_ALLOW_HTTP` chuyển `"false"` sau khi rà soát xong; bật **cả hai** `cloudflared.yaml` + `cloudflared-network-policy.yaml` trong `kustomization.yaml` chỉ sau khi duyệt D6/D7 và đã có `cloudflare-tunnel-token`. `auth.example.com` (nếu chọn D7(a)) trỏ `http://keycloak:8180` (ExternalName → `host.minikube.internal`) **chỉ /realms/core-banking/***; NetworkPolicy mặc định **không** mở egress tới `keycloak:8180` — cần bổ sung `ipBlock` tường minh cho IP `host.minikube.internal` tại thời điểm apply nếu bật auth host. Chạy `bash deploy/local/check-tunnel-scope.sh` trước và sau khi bật.

Quy trình an toàn: `bash deploy/local/check-oidc-alignment.sh` → `bash deploy/local/render-oidc-config.sh https://auth.<domain> /tmp/opencode/oidc` → review file render → Developer áp dụng thủ công Keycloak + ConfigMap + Cloudflare → chạy lại check + smoke login từng portal. Không tự import realm (sẽ ảnh hưởng client/service account hiện có), không tự đổi DNS/Tunnel.

## 8) Acceptance criteria Phase 7
- [ ] `k8s-status.sh` và `k8s-smoke.sh` chạy được không cần sửa cluster.
- [ ] `backup-postgres.sh` tạo file `PGDMP` hợp lệ cho cả `core_banking` và `keycloak`, lưu ngoài repo.
- [ ] Đã diễn tập restore sang DB tạm + `flyway validate` + smoke (chưa thực hiện; chờ môi trường có cluster).
- [ ] Rollback app bằng `--rollback` thành công mà không đổi DB (chưa thực hiện).
- [ ] Mọi secret có chủ sở hữu + lịch rotate; không có secret trong Git/image/log.
