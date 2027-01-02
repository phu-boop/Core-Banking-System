# Spec: VS Code Task `Flyway: Migrate` (Core-Banking-System)

## 1) Mục tiêu và phạm vi
- **Mục tiêu**: bổ sung VS Code task để chạy Flyway migration thủ công theo từng microservice, đúng DB/schema/config hiện có, không hardcode secret.
- **Phạm vi spec**: phân tích hiện trạng + thiết kế + nội dung `.vscode/tasks.json` đề xuất. **Không áp dụng thay đổi cấu hình dự án trong spec này**.
- **Ràng buộc đã tuân thủ khi lập spec**:
  - Không chạy migration/DB command nào.
  - Không chạy `clean`/`repair`/`baseline`/`undo`/reset DB.
  - Không thay đổi schema/dữ liệu.
  - Không chỉnh sửa file cấu hình hiện tại của dự án (chỉ tạo tài liệu spec mới).

## 2) Hiện trạng Flyway (bằng chứng source)

### 2.1 VS Code tasks hiện tại
- File: `.vscode/tasks.json`.
- Chỉ có task chạy ứng dụng Spring Boot: `Dev: Run All` (dependsOn 8 service, chạy parallel, `group.kind=build`, `isDefault=true`) và các task `Dev: Identity/Account/Party/Branch/Identity Provisioner/Transfer/Ledger/Notification Service`.
- Pattern task app hiện tại:
  - `type: shell`
  - `command`: `set -a; source services/<service>/.env; set +a; exec ./mvnw -f services/<service>/pom.xml spring-boot:run -Dspring-boot.run.profiles=local`
  - `options.cwd: ${workspaceFolder}`
  - `isBackground: true`
  - `problemMatcher: []`
- **Không có task Flyway nào**. Không có `inputs`.

### 2.2 Maven/Flyway build hiện tại
- Root aggregator: `pom.xml` (modules `services/*`, `tools/identity-provisioner-cli`; không có Flyway plugin management chung).
- Maven wrapper có sẵn ở root: `./mvnw`, `./mvnw.cmd` (task hiện tại đã dùng `./mvnw`).
- Dependency Flyway (runtime) có ở các service có DB: `flyway-core` + `flyway-database-postgresql` (xác nhận trong `services/*/pom.xml`).
- **Chỉ `services/identity-service/pom.xml` có `flyway-maven-plugin`**:
  - cấu hình: `url=${env.IDENTITY_DATASOURCE_URL}`, `user=identity_service_migrator`, `password=${env.IDENTITY_SERVICE_MIGRATOR_PASSWORD}`
  - `schemas/defaultSchema=identity_schema`
  - `locations=filesystem:${project.basedir}/src/main/resources/db/migration`
  - có plugin dependency `flyway-database-postgresql` + `postgresql`.
- Version Flyway đang được Spring Boot parent quản lý trong workspace (kiểm tra bằng Maven wrapper, không chạy migration): `11.7.2` (`help:evaluate -Dexpression=flyway.version`).

### 2.3 Hành vi Flyway khi app startup (theo `application.yml`)
- **Tắt Flyway lúc startup (`spring.flyway.enabled: false`)**: `identity-service`, `party-service`, `branch-service`, `corporate-service`, `transfer-service`, `identity-provisioner`, `service-template`.
- **Bật Flyway lúc startup (`spring.flyway.enabled: true`)**: `audit-service`, `notification-service`, `payment-service`, `reporting-service`.
- **Không đặt `enabled:false` và có cấu hình schema Flyway** (Spring Boot Flyway auto-config mặc định sẽ chạy khi datasource hợp lệ): `account-service` (`schemas/defaultSchema=account_schema`), `ledger-service` (`schemas/defaultSchema=ledger_schema`).
- `api-docs-service` không có datasource/Flyway.

### 2.4 Migration files thực tế
Thư mục `services/*/src/main/resources/db/migration/`:

| Service | Có migration | Số file SQL | File (thực tế) |
|---|---:|---:|---|
| account-service | Có | 2 | `V1__create_account_tables.sql`, `V2__account_create_idempotency_and_audit.sql` |
| audit-service | Có | 2 | `V1__create_audit_tables.sql`, `V2__create_processed_event.sql` |
| branch-service | Có | 1 | `V1__create_branch_tables.sql` |
| corporate-service | Có | 5 | `V1__create_organization_table.sql` ... `V5__add_membership_user_id.sql` |
| identity-provisioner | Không | 0 | (không có thư mục migration) |
| identity-service | Có | 18 | `V1__...` đến `V10__...` (catalog/role versions/seed/provisioning/party-directory/retail seed) |
| ledger-service | Có | 2 | `V1__create_ledger_tables.sql`, `V2__add_ledger_balance_invariant.sql` |
| notification-service | Có | 7 | `V1__...` đến `V7__create_otp_tokens.sql` |
| party-service | Có | 1 | `V1__create_party_tables.sql` |
| payment-service | Có | 2 | `V1__create_payment_tables.sql`, `V2__create_payment_submission_outbox.sql` |
| reporting-service | Có | 2 | `V1__create_reporting_tables.sql`, `V2__create_processed_event.sql` |
| service-template | Không | 0 | (không có thư mục migration) |
| transfer-service | Có | 6 | `V1__...` đến `V6__add_unknown_status.sql` |
| api-docs-service | Không | 0 | (không có datasource/migration) |

### 2.5 Local DB/env/profile hiện trạng (liên quan Flyway)
- `deploy/local/docker-compose.yml`: Postgres `postgres:17.12`, DB `${POSTGRES_DB:-core_banking}`, port `${POSTGRES_HOST_PORT:-5432}`; có Keycloak/Kafka.
- `deploy/local/.env.example`: có `POSTGRES_*`, `KAFKA_*`, `KEYCLOAK_*` và password cho role migrator/app theo service (`*_SERVICE_MIGRATOR_PASSWORD`, `*_SERVICE_APP_PASSWORD`).
- `deploy/local/postgres/init/10-create-service-roles.sh`: tạo role `<service>_migrator` / `<service>_app`, schema `<service>_schema`, cấp quyền DDL cho migrator trên schema riêng. (đọc password từ env; không hardcode secret).
- `application.yml` của service import env file: `optional:file:./.env[.properties]` và `optional:file:./services/<service>/.env[.properties]`.
- `application-local.yml` tồn tại cho nhiều service nhưng **không override datasource/flyway** (chỉ là profile file; không thấy key datasource/flyway). Task Dev hiện tại chạy với `-Dspring-boot.run.profiles=local`.
- Service `.env.example` có sự không đồng nhất:
  - Có biến migrator rõ ràng: `transfer-service/.env.example` (`TRANSFER_SERVICE_MIGRATOR_PASSWORD`), `identity-provisioner/.env.example` (dùng provisioner role; nhưng service không có migration).
  - Đa số chỉ có URL/USERNAME/PASSWORD runtime (`account/ledger/audit/notification/payment/reporting/identity/party/branch/corporate`).
  - `identity-service` dùng `IDENTITY_DATASOURCE_*` cho app nhưng plugin/README dùng `IDENTITY_SERVICE_MIGRATOR_PASSWORD` + user `identity_service_migrator`.

### 2.6 Cách chạy Flyway đang được ghi nhận trong repo
- `services/identity-service/README.md`: hướng dẫn chạy `flyway:validate/info/migrate` với `./mvnw -f services/identity-service/pom.xml ...` và yêu cầu `IDENTITY_DATASOURCE_URL` + `IDENTITY_SERVICE_MIGRATOR_PASSWORD`.
- `services/party-service/README.md`: hướng dẫn `./mvnw -f services/party-service/pom.xml flyway:migrate` sau bootstrap ownership; **nhưng `party-service/pom.xml` không có cấu hình `flyway-maven-plugin`** (không nhất quán với identity-service).
- Không thấy script migrate chuyên dụng trong repo.

## 3) Danh sách service cần migration
### 3.1 Cần có trong task `Flyway: Migrate` (service picker)
Chỉ gồm service có thư mục migration SQL thực tế:
- `account-service`
- `audit-service`
- `branch-service`
- `corporate-service`
- `identity-service`
- `ledger-service`
- `notification-service`
- `party-service`
- `payment-service`
- `reporting-service`
- `transfer-service`

### 3.2 Loại trừ khỏi task migrate
- `api-docs-service` (không datasource/migration)
- `identity-provisioner` (có DB config nhưng không có migration SQL)
- `service-template` (không có migration SQL; Flyway disabled)

## 4) Cách kết nối DB/schema (thực tế theo service)

> Nguyên tắc: không hardcode password/secret. Task chỉ đọc env var đã được nạp từ file env do user chọn/chỉ định. Lệnh/task không echo giá trị secret.

| Service | Schema (`defaultSchema`) | JDBC URL env | DB user env (runtime trong app config) | DB password env | Env file local mặc định (đề xuất) | Ghi chú |
|---|---|---|---|---|---|---|
| account-service | `account_schema` | `ACCOUNT_DB_URL` | `ACCOUNT_DB_USERNAME` | `ACCOUNT_DB_PASSWORD` | `services/account-service/.env` | App Flyway không bị tắt. |
| audit-service | `audit_schema` | `AUDIT_DATASOURCE_URL` | `AUDIT_DATASOURCE_USERNAME` | `AUDIT_DATASOURCE_PASSWORD` | `services/audit-service/.env` | App Flyway `enabled:true`. |
| branch-service | `branch_schema` | `BRANCH_DATASOURCE_URL` | `BRANCH_DATASOURCE_USERNAME` | `BRANCH_DATASOURCE_PASSWORD` | `services/branch-service/.env` | App Flyway tắt khi startup. |
| corporate-service | `corporate_schema` | `CORPORATE_DATASOURCE_URL` | `CORPORATE_DATASOURCE_USERNAME` | `CORPORATE_DATASOURCE_PASSWORD` | `services/corporate-service/.env` | App Flyway tắt khi startup. |
| identity-service | `identity_schema` | `IDENTITY_DATASOURCE_URL` | `IDENTITY_DATASOURCE_USERNAME` (app) / migrator nên là `identity_service_migrator` | `IDENTITY_DATASOURCE_PASSWORD` (app) / `IDENTITY_SERVICE_MIGRATOR_PASSWORD` (plugin/README) | `services/identity-service/.env` **+ export migrator vars nếu thiếu** | Service duy nhất có flyway-maven-plugin config sẵn. |
| ledger-service | `ledger_schema` | `LEDGER_DB_URL` | `LEDGER_DB_USERNAME` | `LEDGER_DB_PASSWORD` | `services/ledger-service/.env` | App Flyway không bị tắt. |
| notification-service | `notification_schema` | `NOTIFICATION_DATASOURCE_URL` | `NOTIFICATION_DATASOURCE_USERNAME` | `NOTIFICATION_DATASOURCE_PASSWORD` | `services/notification-service/.env` | App Flyway `enabled:true`. |
| party-service | `party_schema` | `PARTY_DATASOURCE_URL` | `PARTY_DATASOURCE_USERNAME` | `PARTY_DATASOURCE_PASSWORD` | `services/party-service/.env` | App Flyway tắt khi startup. |
| payment-service | `payment_schema` | `PAYMENT_DATASOURCE_URL` | `PAYMENT_DATASOURCE_USERNAME` | `PAYMENT_DATASOURCE_PASSWORD` | `services/payment-service/.env` | App Flyway `enabled:true`. |
| reporting-service | `reporting_schema` | `REPORTING_DATASOURCE_URL` | `REPORTING_DATASOURCE_USERNAME` | `REPORTING_DATASOURCE_PASSWORD` | `services/reporting-service/.env` | App Flyway `enabled:true`. |
| transfer-service | `transfer_schema` | `TRANSFER_DATASOURCE_URL` | `TRANSFER_DATASOURCE_USERNAME` | `TRANSFER_DATASOURCE_PASSWORD` | `services/transfer-service/.env` | `.env.example` có `TRANSFER_SERVICE_MIGRATOR_PASSWORD` (role migrator riêng). |

### 4.1 Lưu ý quan trọng về credentials (không suy đoán)
- Bootstrap local (`deploy/local/postgres/init/10-create-service-roles.sh`) tạo **role migrator riêng** (`<service>_migrator`) và cấp quyền DDL trên schema; đồng thời tạo role app riêng.
- Tuy nhiên, các file `services/*/.env.example` phần lớn chỉ cung cấp biến runtime DB. Vì vậy **task không được đoán mật khẩu migrator**.
- Spec đề xuất quy tắc an toàn cho task:
  1. Luôn `source services/<service>/.env` (giống task Dev hiện tại) để có URL + credentials đang dùng local.
  2. Nếu muốn chạy đúng role migrator, user phải export thêm biến migrator tương ứng trước khi chạy task (hoặc tự bổ sung vào `.env` local của mình, nhưng việc sửa `.env` là hành động của user, không phải task này tự làm).
  3. Task **fail fast** với thông báo rõ nếu thiếu URL/user/password sau khi load env.

## 5) Lệnh Flyway chính xác từng service (đề xuất chạy thủ công)

### 5.1 Quy ước chung (dùng `./mvnw`, không hardcode secret)
- Chạy từ workspace root.
- Load env của service: `set -a; source services/<service>/.env; set +a`
- Dùng plugin goal có version pin rõ ràng: `org.flywaydb:flyway-maven-plugin:11.7.2:migrate` (phù hợp version Flyway 11.7.2 đang được quản lý trong workspace).
- Không dùng `clean/repair/undo/baseline`.
- Không in password.

### 5.2 Lệnh theo service

> Các lệnh dưới đây dùng biến env runtime đang có trong `application.yml`/`.env.example`. Nếu môi trường của bạn yêu cầu role migrator riêng, hãy thay biến user/password sang biến migrator tương ứng trước khi chạy (đặc biệt `identity-service`, `transfer-service`).

#### account-service
```bash
set -euo pipefail
set -a; source services/account-service/.env; set +a
: "${ACCOUNT_DB_URL:?Missing ACCOUNT_DB_URL}"
: "${ACCOUNT_DB_USERNAME:?Missing ACCOUNT_DB_USERNAME}"
: "${ACCOUNT_DB_PASSWORD:?Missing ACCOUNT_DB_PASSWORD}"
./mvnw -f services/account-service/pom.xml org.flywaydb:flyway-maven-plugin:11.7.2:migrate \
  -Dflyway.url="$ACCOUNT_DB_URL" \
  -Dflyway.user="$ACCOUNT_DB_USERNAME" \
  -Dflyway.password="$ACCOUNT_DB_PASSWORD" \
  -Dflyway.schemas=account_schema \
  -Dflyway.defaultSchema=account_schema \
  -Dflyway.locations=filesystem:$PWD/services/account-service/src/main/resources/db/migration
```

#### audit-service
```bash
set -euo pipefail
set -a; source services/audit-service/.env; set +a
: "${AUDIT_DATASOURCE_URL:?Missing AUDIT_DATASOURCE_URL}"
: "${AUDIT_DATASOURCE_USERNAME:?Missing AUDIT_DATASOURCE_USERNAME}"
: "${AUDIT_DATASOURCE_PASSWORD:?Missing AUDIT_DATASOURCE_PASSWORD}"
./mvnw -f services/audit-service/pom.xml org.flywaydb:flyway-maven-plugin:11.7.2:migrate \
  -Dflyway.url="$AUDIT_DATASOURCE_URL" \
  -Dflyway.user="$AUDIT_DATASOURCE_USERNAME" \
  -Dflyway.password="$AUDIT_DATASOURCE_PASSWORD" \
  -Dflyway.schemas=audit_schema \
  -Dflyway.defaultSchema=audit_schema \
  -Dflyway.locations=filesystem:$PWD/services/audit-service/src/main/resources/db/migration
```

#### branch-service
```bash
set -euo pipefail
set -a; source services/branch-service/.env; set +a
: "${BRANCH_DATASOURCE_URL:?Missing BRANCH_DATASOURCE_URL}"
: "${BRANCH_DATASOURCE_USERNAME:?Missing BRANCH_DATASOURCE_USERNAME}"
: "${BRANCH_DATASOURCE_PASSWORD:?Missing BRANCH_DATASOURCE_PASSWORD}"
./mvnw -f services/branch-service/pom.xml org.flywaydb:flyway-maven-plugin:11.7.2:migrate \
  -Dflyway.url="$BRANCH_DATASOURCE_URL" \
  -Dflyway.user="$BRANCH_DATASOURCE_USERNAME" \
  -Dflyway.password="$BRANCH_DATASOURCE_PASSWORD" \
  -Dflyway.schemas=branch_schema \
  -Dflyway.defaultSchema=branch_schema \
  -Dflyway.locations=filesystem:$PWD/services/branch-service/src/main/resources/db/migration
```

#### corporate-service
```bash
set -euo pipefail
set -a; source services/corporate-service/.env; set +a
: "${CORPORATE_DATASOURCE_URL:?Missing CORPORATE_DATASOURCE_URL}"
: "${CORPORATE_DATASOURCE_USERNAME:?Missing CORPORATE_DATASOURCE_USERNAME}"
: "${CORPORATE_DATASOURCE_PASSWORD:?Missing CORPORATE_DATASOURCE_PASSWORD}"
./mvnw -f services/corporate-service/pom.xml org.flywaydb:flyway-maven-plugin:11.7.2:migrate \
  -Dflyway.url="$CORPORATE_DATASOURCE_URL" \
  -Dflyway.user="$CORPORATE_DATASOURCE_USERNAME" \
  -Dflyway.password="$CORPORATE_DATASOURCE_PASSWORD" \
  -Dflyway.schemas=corporate_schema \
  -Dflyway.defaultSchema=corporate_schema \
  -Dflyway.locations=filesystem:$PWD/services/corporate-service/src/main/resources/db/migration
```

#### identity-service
```bash
set -euo pipefail
set -a; source services/identity-service/.env; set +a
# Identity có plugin Flyway cấu hình sẵn trong pom (user migrator + password env riêng).
# Cần có: IDENTITY_DATASOURCE_URL và IDENTITY_SERVICE_MIGRATOR_PASSWORD.
: "${IDENTITY_DATASOURCE_URL:?Missing IDENTITY_DATASOURCE_URL}"
: "${IDENTITY_SERVICE_MIGRATOR_PASSWORD:?Missing IDENTITY_SERVICE_MIGRATOR_PASSWORD}"
./mvnw -f services/identity-service/pom.xml flyway:migrate
```

#### ledger-service
```bash
set -euo pipefail
set -a; source services/ledger-service/.env; set +a
: "${LEDGER_DB_URL:?Missing LEDGER_DB_URL}"
: "${LEDGER_DB_USERNAME:?Missing LEDGER_DB_USERNAME}"
: "${LEDGER_DB_PASSWORD:?Missing LEDGER_DB_PASSWORD}"
./mvnw -f services/ledger-service/pom.xml org.flywaydb:flyway-maven-plugin:11.7.2:migrate \
  -Dflyway.url="$LEDGER_DB_URL" \
  -Dflyway.user="$LEDGER_DB_USERNAME" \
  -Dflyway.password="$LEDGER_DB_PASSWORD" \
  -Dflyway.schemas=ledger_schema \
  -Dflyway.defaultSchema=ledger_schema \
  -Dflyway.locations=filesystem:$PWD/services/ledger-service/src/main/resources/db/migration
```

#### notification-service
```bash
set -euo pipefail
set -a; source services/notification-service/.env; set +a
: "${NOTIFICATION_DATASOURCE_URL:?Missing NOTIFICATION_DATASOURCE_URL}"
: "${NOTIFICATION_DATASOURCE_USERNAME:?Missing NOTIFICATION_DATASOURCE_USERNAME}"
: "${NOTIFICATION_DATASOURCE_PASSWORD:?Missing NOTIFICATION_DATASOURCE_PASSWORD}"
./mvnw -f services/notification-service/pom.xml org.flywaydb:flyway-maven-plugin:11.7.2:migrate \
  -Dflyway.url="$NOTIFICATION_DATASOURCE_URL" \
  -Dflyway.user="$NOTIFICATION_DATASOURCE_USERNAME" \
  -Dflyway.password="$NOTIFICATION_DATASOURCE_PASSWORD" \
  -Dflyway.schemas=notification_schema \
  -Dflyway.defaultSchema=notification_schema \
  -Dflyway.locations=filesystem:$PWD/services/notification-service/src/main/resources/db/migration
```

#### party-service
```bash
set -euo pipefail
set -a; source services/party-service/.env; set +a
: "${PARTY_DATASOURCE_URL:?Missing PARTY_DATASOURCE_URL}"
: "${PARTY_DATASOURCE_USERNAME:?Missing PARTY_DATASOURCE_USERNAME}"
: "${PARTY_DATASOURCE_PASSWORD:?Missing PARTY_DATASOURCE_PASSWORD}"
./mvnw -f services/party-service/pom.xml org.flywaydb:flyway-maven-plugin:11.7.2:migrate \
  -Dflyway.url="$PARTY_DATASOURCE_URL" \
  -Dflyway.user="$PARTY_DATASOURCE_USERNAME" \
  -Dflyway.password="$PARTY_DATASOURCE_PASSWORD" \
  -Dflyway.schemas=party_schema \
  -Dflyway.defaultSchema=party_schema \
  -Dflyway.locations=filesystem:$PWD/services/party-service/src/main/resources/db/migration
```

#### payment-service
```bash
set -euo pipefail
set -a; source services/payment-service/.env; set +a
: "${PAYMENT_DATASOURCE_URL:?Missing PAYMENT_DATASOURCE_URL}"
: "${PAYMENT_DATASOURCE_USERNAME:?Missing PAYMENT_DATASOURCE_USERNAME}"
: "${PAYMENT_DATASOURCE_PASSWORD:?Missing PAYMENT_DATASOURCE_PASSWORD}"
./mvnw -f services/payment-service/pom.xml org.flywaydb:flyway-maven-plugin:11.7.2:migrate \
  -Dflyway.url="$PAYMENT_DATASOURCE_URL" \
  -Dflyway.user="$PAYMENT_DATASOURCE_USERNAME" \
  -Dflyway.password="$PAYMENT_DATASOURCE_PASSWORD" \
  -Dflyway.schemas=payment_schema \
  -Dflyway.defaultSchema=payment_schema \
  -Dflyway.locations=filesystem:$PWD/services/payment-service/src/main/resources/db/migration
```

#### reporting-service
```bash
set -euo pipefail
set -a; source services/reporting-service/.env; set +a
: "${REPORTING_DATASOURCE_URL:?Missing REPORTING_DATASOURCE_URL}"
: "${REPORTING_DATASOURCE_USERNAME:?Missing REPORTING_DATASOURCE_USERNAME}"
: "${REPORTING_DATASOURCE_PASSWORD:?Missing REPORTING_DATASOURCE_PASSWORD}"
./mvnw -f services/reporting-service/pom.xml org.flywaydb:flyway-maven-plugin:11.7.2:migrate \
  -Dflyway.url="$REPORTING_DATASOURCE_URL" \
  -Dflyway.user="$REPORTING_DATASOURCE_USERNAME" \
  -Dflyway.password="$REPORTING_DATASOURCE_PASSWORD" \
  -Dflyway.schemas=reporting_schema \
  -Dflyway.defaultSchema=reporting_schema \
  -Dflyway.locations=filesystem:$PWD/services/reporting-service/src/main/resources/db/migration
```

#### transfer-service
```bash
set -euo pipefail
set -a; source services/transfer-service/.env; set +a
: "${TRANSFER_DATASOURCE_URL:?Missing TRANSFER_DATASOURCE_URL}"
: "${TRANSFER_DATASOURCE_USERNAME:?Missing TRANSFER_DATASOURCE_USERNAME}"
: "${TRANSFER_DATASOURCE_PASSWORD:?Missing TRANSFER_DATASOURCE_PASSWORD}"
./mvnw -f services/transfer-service/pom.xml org.flywaydb:flyway-maven-plugin:11.7.2:migrate \
  -Dflyway.url="$TRANSFER_DATASOURCE_URL" \
  -Dflyway.user="$TRANSFER_DATASOURCE_USERNAME" \
  -Dflyway.password="$TRANSFER_DATASOURCE_PASSWORD" \
  -Dflyway.schemas=transfer_schema \
  -Dflyway.defaultSchema=transfer_schema \
  -Dflyway.locations=filesystem:$PWD/services/transfer-service/src/main/resources/db/migration
```

## 6) Thiết kế task VS Code

### 6.1 Task bắt buộc
- **Label**: `Flyway: Migrate`
- **Mục đích**: chạy Flyway migrate cho **1 service được chọn**.
- **Cách chọn service**: `inputs` kiểu `pickString` (VS Code Tasks input) với danh sách service có migration.
- **Command**: `shell` + `bash -lc` (hoặc shell mặc định Linux) chạy từ `${workspaceFolder}`; dùng `./mvnw`.
- **Env/profile**:
  - Load env theo service: `source services/<service>/.env` (giống convention task Dev hiện tại).
  - Không truyền profile Spring Boot vì dùng Maven Flyway plugin (không chạy app). `application-local.yml` hiện không override datasource/flyway.
  - Fail fast khi thiếu biến env bắt buộc.
- **Không hardcode secret**: chỉ đọc biến env; không echo password.
- **Không ảnh hưởng task chạy app**: task mới độc lập, không thêm vào `Dev: Run All.dependsOn`, không đổi task Dev hiện có.
- **An toàn**: chỉ gọi goal `migrate`.

### 6.2 Task tùy chọn (nếu team muốn)
- **Label**: `Flyway: Migrate All` (optional).
- Chạy tuần tự các service có migration theo thứ tự cố định; dừng ngay khi service fail (`set -e`).
- Rủi ro cao hơn (chạy nhầm nhiều schema/DB nếu env sai) nên mặc định **không bắt buộc**. Nếu thêm, vẫn không nối vào `Dev: Run All`.

### 6.3 Mapping nội bộ task (phải khớp source)
Task cần map theo service:
- `account-service` -> `ACCOUNT_DB_URL/USERNAME/PASSWORD`, schema `account_schema`
- `audit-service` -> `AUDIT_DATASOURCE_URL/USERNAME/PASSWORD`, schema `audit_schema`
- `branch-service` -> `BRANCH_DATASOURCE_URL/USERNAME/PASSWORD`, schema `branch_schema`
- `corporate-service` -> `CORPORATE_DATASOURCE_URL/USERNAME/PASSWORD`, schema `corporate_schema`
- `identity-service` -> dùng plugin config sẵn của pom (`flyway:migrate`), yêu cầu `IDENTITY_DATASOURCE_URL` + `IDENTITY_SERVICE_MIGRATOR_PASSWORD`; schema `identity_schema`
- `ledger-service` -> `LEDGER_DB_URL/USERNAME/PASSWORD`, schema `ledger_schema`
- `notification-service` -> `NOTIFICATION_DATASOURCE_URL/USERNAME/PASSWORD`, schema `notification_schema`
- `party-service` -> `PARTY_DATASOURCE_URL/USERNAME/PASSWORD`, schema `party_schema`
- `payment-service` -> `PAYMENT_DATASOURCE_URL/USERNAME/PASSWORD`, schema `payment_schema`
- `reporting-service` -> `REPORTING_DATASOURCE_URL/USERNAME/PASSWORD`, schema `reporting_schema`
- `transfer-service` -> `TRANSFER_DATASOURCE_URL/USERNAME/PASSWORD`, schema `transfer_schema`

## 7) Nội dung `.vscode/tasks.json` đề xuất (KHÔNG áp dụng)

> Đề xuất dưới đây chỉ là nội dung tham chiếu. **Không ghi đè `.vscode/tasks.json` hiện tại nếu chưa được review/approve.** Khi áp dụng, chỉ cần *thêm* task/input mới, giữ nguyên toàn bộ task `Dev:*` hiện có.

```jsonc
{
  "version": "2.0.0",
  "tasks": [
    // ... GIỮ NGUYÊN TOÀN BỘ TASK DEV HIỆN CÓ ...

    {
      "label": "Flyway: Migrate",
      "type": "shell",
      "command": "bash -lc 'set -euo pipefail; svc=\"${input:flywayService}\"; envFile=\"services/$svc/.env\"; if [ -f \"$envFile\" ]; then set -a; source \"$envFile\"; set +a; else echo \"Missing env file: $envFile\" >&2; exit 1; fi; case \"$svc\" in account-service) urlVar=ACCOUNT_DB_URL; userVar=ACCOUNT_DB_USERNAME; passVar=ACCOUNT_DB_PASSWORD; schema=account_schema ;; audit-service) urlVar=AUDIT_DATASOURCE_URL; userVar=AUDIT_DATASOURCE_USERNAME; passVar=AUDIT_DATASOURCE_PASSWORD; schema=audit_schema ;; branch-service) urlVar=BRANCH_DATASOURCE_URL; userVar=BRANCH_DATASOURCE_USERNAME; passVar=BRANCH_DATASOURCE_PASSWORD; schema=branch_schema ;; corporate-service) urlVar=CORPORATE_DATASOURCE_URL; userVar=CORPORATE_DATASOURCE_USERNAME; passVar=CORPORATE_DATASOURCE_PASSWORD; schema=corporate_schema ;; identity-service) : \"${IDENTITY_DATASOURCE_URL:?Missing IDENTITY_DATASOURCE_URL}\"; : \"${IDENTITY_SERVICE_MIGRATOR_PASSWORD:?Missing IDENTITY_SERVICE_MIGRATOR_PASSWORD}\"; exec ./mvnw -f services/identity-service/pom.xml flyway:migrate ;; ledger-service) urlVar=LEDGER_DB_URL; userVar=LEDGER_DB_USERNAME; passVar=LEDGER_DB_PASSWORD; schema=ledger_schema ;; notification-service) urlVar=NOTIFICATION_DATASOURCE_URL; userVar=NOTIFICATION_DATASOURCE_USERNAME; passVar=NOTIFICATION_DATASOURCE_PASSWORD; schema=notification_schema ;; party-service) urlVar=PARTY_DATASOURCE_URL; userVar=PARTY_DATASOURCE_USERNAME; passVar=PARTY_DATASOURCE_PASSWORD; schema=party_schema ;; payment-service) urlVar=PAYMENT_DATASOURCE_URL; userVar=PAYMENT_DATASOURCE_USERNAME; passVar=PAYMENT_DATASOURCE_PASSWORD; schema=payment_schema ;; reporting-service) urlVar=REPORTING_DATASOURCE_URL; userVar=REPORTING_DATASOURCE_USERNAME; passVar=REPORTING_DATASOURCE_PASSWORD; schema=reporting_schema ;; transfer-service) urlVar=TRANSFER_DATASOURCE_URL; userVar=TRANSFER_DATASOURCE_USERNAME; passVar=TRANSFER_DATASOURCE_PASSWORD; schema=transfer_schema ;; *) echo \"Unsupported service: $svc\" >&2; exit 1 ;; esac; url=\"${!urlVar:-}\"; user=\"${!userVar:-}\"; pass=\"${!passVar:-}\"; if [ -z \"$url\" ]; then echo \"Missing $urlVar\" >&2; exit 1; fi; if [ -z \"$user\" ]; then echo \"Missing $userVar\" >&2; exit 1; fi; if [ -z \"$pass\" ]; then echo \"Missing $passVar\" >&2; exit 1; fi; exec ./mvnw -f \"services/$svc/pom.xml\" org.flywaydb:flyway-maven-plugin:11.7.2:migrate -Dflyway.url=\"$url\" -Dflyway.user=\"$user\" -Dflyway.password=\"$pass\" -Dflyway.schemas=\"$schema\" -Dflyway.defaultSchema=\"$schema\" -Dflyway.locations=\"filesystem:${workspaceFolder}/services/$svc/src/main/resources/db/migration\"'",
      "options": {
        "cwd": "${workspaceFolder}"
      },
      "problemMatcher": [],
      "detail": "Run Flyway migrate for one selected service (uses service .env; no hardcoded secrets)"
    }

    // OPTIONAL (chỉ thêm nếu team đồng ý):
    // {
    //   "label": "Flyway: Migrate All",
    //   "type": "shell",
    //   "command": "bash -lc 'set -euo pipefail; for svc in account-service audit-service branch-service corporate-service identity-service ledger-service notification-service party-service payment-service reporting-service transfer-service; do echo \"== Flyway migrate: $svc ==\"; code --version >/dev/null 2>&1 || true; done; echo \"Use Flyway: Migrate per service (recommended).\"; exit 1'",
    //   "options": { "cwd": "${workspaceFolder}" },
    //   "problemMatcher": [],
    //   "detail": "Placeholder - intentionally not auto-running all migrations"
    // }
  ],
  "inputs": [
    {
      "id": "flywayService",
      "type": "pickString",
      "description": "Chọn service để chạy Flyway migrate",
      "options": [
        "account-service",
        "audit-service",
        "branch-service",
        "corporate-service",
        "identity-service",
        "ledger-service",
        "notification-service",
        "party-service",
        "payment-service",
        "reporting-service",
        "transfer-service"
      ],
      "default": "identity-service"
    }
  ]
}
```

### 7.1 Ghi chú thiết kế cho JSON đề xuất
- Dùng `inputs.pickString` của VS Code Tasks (chuẩn VS Code) để chọn service.
- Dùng `./mvnw` và `filesystem:${workspaceFolder}/services/$svc/src/main/resources/db/migration` để không phụ thuộc cwd ngoài workspace root.
- `identity-service` đi theo plugin config có sẵn trong pom (đúng source hiện có/README).
- Các service khác dùng Maven plugin goal có version rõ ràng + truyền tham số Flyway từ env vars đã load (không hardcode).
- Task là foreground (không `isBackground`) vì migrate là tác vụ có kết thúc; phù hợp xem log kết quả.

## 8) Rủi ro / lưu ý

1. **Khác biệt credentials runtime vs migrator (rủi ro chính)**
   - Local init tạo role `<service>_migrator` riêng; nhiều `.env.example` service chỉ có user runtime. Chạy migrate bằng runtime user có thể thiếu quyền DDL (tùy DB đã bootstrap).
   - `identity-service` đặc biệt: app dùng `IDENTITY_DATASOURCE_*` nhưng plugin/README yêu cầu `IDENTITY_SERVICE_MIGRATOR_PASSWORD` và user `identity_service_migrator`.

2. **Không đồng nhất cách chạy hiện có**
   - Chỉ `identity-service` có `flyway-maven-plugin` trong pom. `party-service` README có lệnh `flyway:migrate` nhưng pom không cấu hình plugin -> có thể gây nhầm khi chạy thực tế.

3. **Rủi ro plugin dependency khi gọi goal trực tiếp**
   - Flyway 10+ tách database support module. `identity-service` đã khai báo plugin dependency `flyway-database-postgresql`; các service khác chưa có cấu hình plugin tương tự. Nếu chạy goal trực tiếp mà plugin không resolve đủ DB module trong môi trường thực tế, lệnh có thể fail. Khi đó cần follow-up (được approve) để chuẩn hóa plugin config Maven hoặc chọn cơ chế chạy khác.

4. **Không chạy destructive commands**
   - Task chỉ dùng `migrate`. Không thêm `clean/repair/undo/baseline`.

5. **Env file / secret hygiene**
   - Không hardcode password/token/secret trong task.
   - Không echo biến mật khẩu.
   - Chỉ `source` file env local của service khi chạy task; không sửa `.env`.

6. **Sai service/sai env = migrate nhầm schema**
   - Task có picker service nhưng vẫn phụ thuộc nội dung `.env` local. Cần kiểm tra đúng service trước khi chạy.

7. **Service có Flyway bật lúc app startup**
   - `account/ledger/audit/notification/payment/reporting` không tắt Flyway ở app startup (hoặc bật rõ ràng). Chạy task migrate thủ công có thể là dư thừa nhưng thường an toàn nếu versioned migrations đã đồng bộ; vẫn nên dùng khi cần kiểm soát thời điểm migrate.

8. **Không áp dụng task này tự động vào `.vscode/tasks.json` trong bước spec**
   - Repo đang có thay đổi local khác; tránh đụng file cấu hình hiện tại.

## 9) Hướng dẫn sử dụng (sau khi được approve áp dụng task)

1. Đảm bảo Postgres local đang chạy và DB/schema/roles đã bootstrap đúng (tham chiếu `deploy/local/docker-compose.yml`, `deploy/local/postgres/init/10-create-service-roles.sh`, README service liên quan).
2. Đảm bảo file `services/<service>/.env` tồn tại và có đủ biến DB cho service được chọn.
3. Với `identity-service`: đảm bảo có `IDENTITY_DATASOURCE_URL` và `IDENTITY_SERVICE_MIGRATOR_PASSWORD` trong môi trường được nạp (theo README/pom).
4. Mở VS Code Command Palette -> `Tasks: Run Task` -> chọn **`Flyway: Migrate`**.
5. Chọn đúng service từ picker.
6. Quan sát terminal output; nếu thiếu env var, task sẽ fail fast với tên biến bị thiếu (không lộ secret).
7. Không dùng task này cho `clean/repair/undo/baseline`. Nếu cần thao tác đặc biệt, lập phương án riêng và xin approve.

## 10) Đề xuất follow-up (cần approve riêng, không làm trong spec này)
- Chuẩn hóa cách chạy Flyway cho tất cả service có migration (hiện chỉ identity-service có plugin config đầy đủ).
- Chuẩn hóa biến env migrator/runtime trong `services/*/.env.example` để khớp với bootstrap role `<service>_migrator`.
- Cân nhắc thêm task `Flyway: Info`/`Flyway: Validate` (read-only) nếu team cần quan sát trạng thái migration mà không áp dụng.
- Cân nhắc `Flyway: Migrate All` chỉ khi đã có preflight check chặt (env đúng, DB đúng, thứ tự rõ ràng) và team chấp nhận rủi ro.
