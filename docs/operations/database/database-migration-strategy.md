# Database Migration Strategy (Banking-Safe, TO-BE)

> **Trạng thái:** DESIGN (read-only). Không chạy Flyway/migration/backup/restore nào.

## 1) AS-IS audit Flyway theo service

Bảng dưới đây từ `services/*/src/main/resources/application.yml`, `services/*/src/main/resources/db/migration/*.sql`, `deploy/local/postgres/init/10-create-service-roles.sh` và K8s manifests.

| Service | Số file SQL | `spring.flyway.enabled` | Schema | Flyway user / password AS-IS | Ghi chú |
|---|---:|---|---|---|---|
| account | 2 | **không khai báo** (mặc định true) | `account_schema` | datasource app user | K8s dùng `account_service_app` |
| ledger | 2 | **không khai báo** (mặc định true) | `ledger_schema` | datasource app user | K8s dùng `ledger_service_app` |
| audit | 2 | `true` | `audit_schema` | datasource app user | Auto migrate khi app start |
| payment | 2 | `true` | `payment_schema` | datasource app user | Auto migrate khi app start |
| reporting | 2 | `true` | `reporting_schema` | datasource app user | Auto migrate khi app start |
| notification | 7 | `true` | `notification_schema` | `notification_service_migrator` / `${NOTIFICATION_SERVICE_MIGRATOR_PASSWORD}` | Manifest inject riêng từ `notification-service-migrator-credentials` (**secret bị thiếu trong setup script**) |
| transfer | 6 | `false` | `transfer_schema` | `transfer_service_migrator` / `${TRANSFER_SERVICE_MIGRATOR_PASSWORD}` | Cấu hình migrator nhưng **manifest không inject** biến này; Flyway tắt |
| identity | 19 | `false` | `identity_schema` | — | Chỉ `services/identity-service/pom.xml` có `flyway-maven-plugin` (`identity_service_migrator` + `IDENTITY_SERVICE_MIGRATOR_PASSWORD`) |
| party | 1 | `false` | — | — | — |
| branch | 1 | `false` | — | — | — |
| corporate | 5 | `false` | — | — | — |
| identity-provisioner | 0 | (không có Flyway) | — | — | Không deploy K8s |

**Phân tích AS-IS:**
- **Không đồng nhất**: 6 service để mặc định/true (`account, ledger, audit, payment, reporting, notification`), 5 service tắt rõ (`identity, party, branch, corporate, transfer`), 1 service có Maven plugin riêng (`identity`) → **không có ownership migration tập trung**.
- **Phân quyền DB đã có nền tốt**: `10-create-service-roles.sh` tạo `<svc>_service_migrator` (owner của `<svc>_schema`) và `<svc>_service_app` (chỉ `USAGE ON SCHEMA`, không DDL mặc định). Tuy nhiên 5 service (`account, ledger, audit, payment, reporting`) đang chạy Flyway bằng **app user** thay vì migrator user → **GAP least-privilege** (cần xác minh GRANT thực tế trên DB của Developer, `UNKNOWN`).
- **Không có** backup script, migration Job, approval gate, checksum/lock policy, hay runbook recovery trong repo.
- Postgres lưu ở Docker Compose named volume `postgres-data` (`deploy/local/docker-compose.yml:38`) → nằm **ngoài** cluster; mất volume = mất toàn bộ schema + Keycloak DB.

## 2) Nguyên tắc TO-BE (banking-safe)

1. **Mỗi service sở hữu đúng một schema**; chỉ `<svc>_service_migrator` được phép DDL trên schema đó. App runtime luôn dùng `<svc>_service_app` (DML only), `spring.flyway.enabled=false` ở tất cả Deployment runtime.
2. **Migration chạy như một bước tường minh trước deploy** (`Kubernetes Job` riêng, một service/schema mỗi lần, dùng migrator credentials qua Secret), **không** tự động khi mọi pod khởi động.
3. **Backward-compatible / expand–contract**:
   - **Expand** ( migration thêm column/table nullable, default, index concurrently, view mới ) → deploy app chịu được **cả N và N+1** → chạy ổn định → sau đó mới **Contract** (xoá column cũ / rename / drop table) ở release riêng, có approval riêng.
   - **Không** thực hiện `DROP COLUMN`, `DROP TABLE`, `TRUNCATE`, `UPDATE` số lượng lớn không kiểm soát trong cùng release với deploy app.
4. **Không edit file migration đã apply** (Flyway checksum drift); mọi sửa là migration version mới; `flyway validate` trong CI.
5. **Approval + Backup + Recovery** trước mọi migration lên DB có dữ liệu thật; không tự động `flyway undo` (Redgate Flyway: undo migration là tùy chọn, giả định versioned migration đã thành công hoàn toàn và **không** xử lý an toàn destructive/DDL không transaction).
6. **Idempotent & có timeout/lock**: migration Job có `activeDeadlineSeconds`, `backoffLimit: 0`, `flyway.lock-timeout` rõ ràng; không chạy song song 2 Job trên cùng schema.

## 3) Luồng TO-BE

```mermaid
flowchart TD
    DEV[Developer thêm V__migration.sql\ntrong 1 service] --> CI[CI: Flyway validate / check checksum\n+ test trên Postgres ephemeral\n+ review schema diff]
    CI --> APPROVE[Approval Gate\nschema owner + DB reviewer]
    APPROVE --> BACKUP[Backup trước migrate\npg_dump/PITR snapshot\nlưu ngoài cluster]
    BACKUP --> JOB[Pre-deploy Job\nimage = service image\nenv = *_DATASOURCE_* + MIGRATOR_PASSWORD\nflyway migrate -schema=<svc>_schema]
    JOB -->|fail| HALT[Dừng CD\nkhông deploy app\nkhông auto undo\nđiều tra + restore nếu cần]
    JOB -->|pass| DEPLOY[Deploy app N+1\napp role DML only\nflyway.enabled=false]
    DEPLOY --> SMOKE[Rollout + health + smoke]
    SMOKE -->|ổn định| CONTRACT{Release tiếp theo\ncó destructive cleanup?}
    CONTRACT -->|có| APPROVE2[Approval riêng + backup\nContract migration]
```

### Cấu hình mục tiêu (Phase 2–3)
- Tất cả service: `spring.flyway.enabled: false` trong `application.yml` (hoặc override `SPRING_FLYWAY_ENABLED=false` ở manifests K8s), trừ khi chạy trong Job migration.
- Mỗi Job nhận: `*_DATASOURCE_URL`, `*_DATASOURCE_USERNAME=<svc>_service_migrator`, `*_DATASOURCE_PASSWORD` từ `<svc>-service-migrator-credentials`, `SPRING_FLYWAY_ENABLED=true`, `SPRING_FLYWAY_SCHEMAS=<svc>_schema`, `SPRING_FLYWAY_DEFAULT_SCHEMA=<svc>_schema` (và `flyway.user/password` cho `notification`, `transfer` theo cấu hình hiện có của chúng).
- `identity-service` có sẵn `flyway-maven-plugin`: có thể dùng làm nền cho Job migration hoặc chuyển thống nhất sang Spring Boot Flyway CLI trong JAR — **cần Developer chọn** (UNKNOWN).
- **Đã bổ sung** tạo `<svc>-service-migrator-credentials` cho cả 11 service trong `deploy/local/setup-minikube-local.sh` (từ `*_SERVICE_MIGRATOR_PASSWORD` trong `.env`).
- **Đã có script thực thi tường minh** `deploy/local/run-migration.sh <service> --confirmed`: yêu cầu `MIGRATION_APPROVER` + backup `core_banking` mới (<24h), tạo ConfigMap SQL + Job `flyway/flyway:11@sha256:782c...` (`backoffLimit: 0`, `activeDeadlineSeconds: 600`, `FLYWAY_PASSWORD` qua `secretKeyRef`, không lộ password trong args), validateOnMigrate=true, baselineOnMigrate=false, ghi `deploy/local/migrations-history.jsonl`; fail → dừng CD, không auto undo.

## 4) Backup & Recovery (TO-BE, chưa thiết lập)
| Hạng mục | Đề xuất | Ghi chú |
|---|---|---|
| Trước migration | `pg_dump --schema=<svc>_schema --format=custom` (hoặc `pg_basebackup` toàn cụm nếu ảnh hưởng nhiều schema), đóng dấu bằng git SHA + timestamp | Lưu **ngoài** `postgres-data` và ngoài Git; retention tối thiểu 7 ngày local |
| PITR | Bật WAL archive nếu yêu cầu RPO thấp | **UNKNOWN**: RPO/RTO mục tiêu của Developer chưa có |
| Restore drill | Restore sang DB tạm, chạy `flyway validate` + smoke đọc/ghi | Định kỳ trước khi tin vào backup |
| Keycloak DB | Export realm (`realm-core-banking.json` hiện có trong Git như baseline, không chứa secret) + backup DB `keycloak` | Cần đồng bộ khi đổi redirectUris cho public hostname |
| Kafka | Compose **không có volume** → không có backup event/offset; rủi ro mất outbox/event khi recreate Kafka | Cần quyết định có bật persistence cho Kafka không (`UNKNOWN`) |
| Postgres volume | `postgres-data` trên host; **không** `docker compose down -v` khi có dữ liệu | Đánh dấu cảnh báo trong runbook |

**Recovery policy:**
- App lỗi sau migration **không** tự động rollback DB; ưu tiên回滚 app về N (backward-compatible) hoặc fix-forward bằng migration mới.
- Chỉ restore từ backup / PITR khi có approval của DB owner; ghi rõ điểm thời gian, mất dữ liệu có thể xảy ra (đặc biệt giao dịch tiền).
- Tuyệt đối không auto `DROP`/`TRUNCATE` khi rollback.

## 5) Responsibilities
| Vai trò | Trách nhiệm |
|---|---|
| Service owner | Viết migration backward-compatible, chịu trách nhiệm schema của mình |
| DB reviewer / Developer | Duyệt schema diff, destructive script, backup & restore |
| CI | `flyway validate`, test migration trên DB sạch + DB có data mẫu |
| CD | Chạy Migration Job trước deploy, dừng ngay khi Job fail |
| Postgres (Compose) | Lưu trữ dữ liệu, role migrator/app tách biệt |

## 6) Risks & Checklist
| Rủi ro | Giảm thiểu |
|---|---|
| App khởi động tự migrate với app user | `flyway.enabled=false` ở runtime, DDL chỉ qua Job + migrator Secret |
| Migration chạy song song / lock DB | 1 Job/schema, `backoffLimit: 0`, lock timeout, concurrency group |
| Checksum mismatch do sửa file cũ | `flyway validate` trong CI, policy không edit applied migration |
| Mất `postgres-data` | Backup ngoài volume, không `down -v`, cảnh báo trong runbook |
| Expand/contract bị gộp làm 1 release | Bắt buộc 2 release tách biệt cho đổi destructive |

**Checklist trước Phase 1/4**
- [ ] Xác nhận GRANT hiện tại của `<svc>_service_app` và `<svc>_service_migrator` trên DB Developer (`UNKNOWN`).
- [ ] Xác nhận chiến lược `identity-service`: Maven plugin vs Spring Boot Flyway trong Job.
- [ ] Xác nhận RPO/RTO, vị trí lưu backup, và ai là approval owner cho migration.
- [ ] Bổ sung 3 secret bị thiếu + tạo migrator secrets cho phase deploy.

**Acceptance Criteria**
- [ ] Mọi Deployment runtime có `spring.flyway.enabled=false`; app user không có quyền DDL.
- [ ] Migration Job chạy thành công với migrator user, ghi log version/ checksum; Job fail → CD dừng, app không deploy.
- [ ] Backup được tạo và restore thử thành công trên DB tạm trước khi chạy migration đầu tiên qua pipeline.
- [ ] Không có `flyway undo` / destructive auto rollback nào trong workflow.
