# Phân tích mã nguồn Core-Banking-System

> **Phạm vi & phương pháp:** Báo cáo này là kết quả phân tích tĩnh (read-only) mã nguồn hiện tại của repository, không chạy ứng dụng, không chạy migration, không sửa source. Mọi kết luận đều dựa trên file/class/function thực tế trong working tree tại thời điểm phân tích. Repository đang có các file sửa đổi chưa commit (đặc biệt `corporate-service`, `transfer-service`, `.github/modernize/**`, `graphify-out/**`); báo cáo phản ánh **working tree hiện tại**, không chỉ `HEAD`.
>
> **Không tiết lộ bí mật:** Báo cáo chỉ mô tả cấu trúc/biến môi trường, không trích xuất giá trị mật khẩu, secret, token hay API key.
>
> **Lần phân tích gần nhất:** Dec 23 — xác minh lại trực tiếp source code các service: `identity-service`, `account-service`, `transfer-service`, `ledger-service`, `party-service`, `corporate-service`, `notification-service`, `audit-service`. Các phát hiện bổ sung được đánh dấu **(updated)**.

---

## 1. Tổng quan dự án

`Core-Banking-System` là một hệ thống ngân hàng lõi (core banking) kiểu microservices, gồm:

- **Backend Java/Spring Boot** trong Maven multi-module reactor (`pom.xml`), chia thành 14 module trong `services/` và 1 CLI trong `tools/`:
  - `identity-service` (danh tính, ánh xạ OIDC subject → user/party, phân quyền theo grant)
  - `identity-provisioner` (cấp phát user/role/party/account ban đầu, maker-checker)
  - `party-service` (khách hàng cá nhân/tổ chức)
  - `branch-service` (chi nhánh)
  - `corporate-service` (tổ chức doanh nghiệp, thành viên, mandate, chính sách & luồng phê duyệt)
  - `account-service` (tài khoản, số dư, trạng thái)
  - `ledger-service` (sổ cái ghi sổ kép, bút toán, đảo bút toán)
  - `transfer-service` (chuyển tiền nội bộ bán lẻ và chuyển tiền doanh nghiệp có phê duyệt)
  - `payment-service` (yêu cầu thanh toán liên ngân hàng + outbox + đối soát)
  - `notification-service` (thông báo trong ứng dụng, consumer Kafka cho `TransferFailed`)
  - `audit-service` (ghi/đọc audit record)
  - `reporting-service` (truy vấn báo cáo & tạo export job)
  - `api-docs-service` (proxy OpenAPI spec + Swagger UI)
  - `service-template` (mẫu service)
- **Frontend Next.js** trong `frontend/` (npm workspaces):
  - `internet-banking` (cổng khách hàng cá nhân, cổng 3000)
  - `admin-portal` (cổng quản trị, cổng 3001)
  - `teller-portal` (cổng giao dịch viên, cổng 3002)
  - `packages/api-contracts`, `packages/auth-utils`, `packages/ui`
  - Ngoài ra còn một app legacy ở thư mục gốc `frontend/app`/`frontend/src` (cấu trúc cũ).
- **Hạ tầng local/dev** trong `deploy/local/` (Docker Compose cho PostgreSQL, Keycloak, Kafka) và **Kubernetes local** trong `deploy/kubernetes/local/` (Deployment/Service/ConfigMap/Secret template).
- **CI** trong `.github/workflows/ci.yml` và smoke script `.github/scripts/workspace-smoke.sh`.

Trạng thái triển khai thực tế (phân loại theo mã nguồn):

| Năng lực | Trạng thái |
|---|---|
| Identity/Party/Branch/Corporate/Account/Ledger/Transfer/Payment/Notification/Audit/Reporting | **IMPLEMENTED** ở mức service/API/DB (có controller, service, repository, migration) |
| Chuyển tiền nội bộ bán lẻ (retail internal transfer) + outbox `TransferFailed` + Kafka consumer notification | **IMPLEMENTED** |
| Chuyển tiền doanh nghiệp có phê duyệt (corporate approval enforcement) | **PARTIALLY IMPLEMENTED** — luồng approval/refresh có, nhưng execution adapter là stub ném `UnsupportedOperationException`; `refreshApproval` không tự submit payment; cancel không hỗ trợ |
| Thanh toán liên ngân hàng | **PARTIALLY IMPLEMENTED** — dùng mock provider (`MockInterbankProviderAdapter`), outbox DB polling, chưa có tích hợp provider thật |
| Reporting export | **PARTIALLY IMPLEMENTED** — chỉ tạo job `ACCEPTED`, không có worker sinh file |
| Báo cáo/audit projection & `processed_events` | **PARTIALLY IMPLEMENTED / NOT IMPLEMENTED** — bảng tồn tại nhưng không có consumer/Kafka listener sử dụng |
| Service discovery / API gateway | **NOT IMPLEMENTED** trong mã nguồn (không có Eureka/Consul/Spring Cloud Gateway; `api-docs-service` chỉ là proxy OpenAPI) |
| Frontend internet-banking BFF cho account/balance/notification/transfer | **IMPLEMENTED** (Next.js route handlers) |
| Admin/teller portal nghiệp vụ đầy đủ | **PARTIALLY IMPLEMENTED** — chủ yếu capability shell/read-only theo README và mã nguồn |
| CI cho frontend | **NOT IMPLEMENTED** — `.github/workflows/ci.yml` chỉ build/test Maven services + Docker image + smoke api-docs |

---

## 2. Tech Stack

### Backend

| Thành phần | Phiên bản / lựa chọn | Bằng chứng |
|---|---|---|
| Java | 21 | `pom.xml`, CI `java-version: "21"` |
| Spring Boot | 3.5.16 | `pom.xml` dependency management / `spring-boot-starter-parent` |
| Build | Maven Wrapper (`./mvnw`), multi-module reactor | `pom.xml` `<modules>` |
| Web | Spring Web MVC + Spring Security | các `*SecurityConfiguration.java` |
| OAuth2 Resource Server | `spring-boot-starter-oauth2-resource-server`, JWT decoder custom (`NimbusJwtDecoder`) | `IdentitySecurityConfiguration`, `AccountSecurityConfiguration`, `LedgerSecurityConfiguration`, `PaymentSecurityConfiguration`, `AuditSecurityConfiguration`... |
| OAuth2 Client | `spring-boot-starter-oauth2-client` cho `client_credentials` (transfer → ledger) | `transfer-service/application.yml`, `TransferLedgerClientConfiguration` |
| Persistence | Spring JDBC (`JdbcTemplate`), Flyway | các `Jdbc*Repository.java`, `db/migration/*.sql` |
| Database | PostgreSQL 17.12 (local compose) | `deploy/local/docker-compose.yml` |
| Messaging | Apache Kafka 3.9.0 (local compose), Spring Kafka | `transfer-service`, `notification-service` |
| Identity Provider | Keycloak 26.1.3 (local compose), realm `core-banking` | `deploy/local/keycloak/realm-core-banking.json` |
| Scheduling | Spring `@Scheduled` cho outbox poller | `TransferFailedEventPublisher`, `PaymentSubmissionDispatcher`, notification delivery dispatcher |
| API docs | Springdoc OpenAPI / Swagger UI + proxy service | `api-docs-service` |

### Frontend

| Thành phần | Phiên bản |
|---|---|
| Next.js | 16.4.6 |
| React / React DOM | 19.3.0 |
| Auth | `next-auth` `^5.0.0-beta.32` (Auth.js v5 beta), provider Keycloak, session JWT |
| Ngôn ngữ | TypeScript 5 |
| Test | Node built-in test runner (`node --test`) |

### Hạ tầng local

- Docker Compose (`deploy/local/docker-compose.yml`): PostgreSQL 17.12, Keycloak 26.1.3, Kafka 3.9.0 (cùng cấu hình cho local/dev).
- Kubernetes manifests (`deploy/kubernetes/local/*.yaml`) cho từng service; hạ tầng ngoài (Postgres/Keycloak/Kafka) trỏ về `host.minikube.internal`.
- Dockerfile multi-stage cho từng service, chạy user không phải root (`USER 10001`).

---

## 3. Cấu trúc thư mục

```
.
├── pom.xml                         # Maven reactor (services + tools)
├── .github/
│   ├── workflows/ci.yml            # CI: secret scan, Maven verify từng service, reactor, Docker build, smoke api-docs
│   └── scripts/workspace-smoke.sh
├── services/
│   ├── identity-service/           # identity_schema, Flyway disabled, port 8080
│   ├── identity-provisioner/       # identity_schema, Flyway disabled, port 8084
│   ├── party-service/              # party_schema, Flyway disabled, port 8081
│   ├── branch-service/             # branch_schema, Flyway disabled, port 8082
│   ├── corporate-service/          # corporate_schema, Flyway disabled, port 8083
│   ├── account-service/            # account_schema, Flyway enabled, port 8085
│   ├── ledger-service/             # ledger_schema, Flyway enabled, port 8086
│   ├── transfer-service/           # transfer_schema, Flyway disabled, port 8085 (mặc định, trùng account)
│   ├── payment-service/            # payment_schema, Flyway enabled, port 8086 (trùng ledger)
│   ├── notification-service/       # notification_schema, Flyway enabled, port 8088
│   ├── audit-service/              # audit_schema, Flyway enabled, port 8087
│   ├── reporting-service/          # reporting_schema, Flyway enabled, port 8088 (trùng notification)
│   ├── api-docs-service/           # proxy OpenAPI, port 8090
│   └── service-template/
├── tools/
│   └── identity-provisioner-cli/   # CLI gọi provisioner API
├── frontend/
│   ├── apps/
│   │   ├── internet-banking/       # Next.js 3000, BFF route handlers, Auth.js
│   │   ├── admin-portal/           # Next.js 3001
│   │   └── teller-portal/          # Next.js 3002
│   ├── packages/{api-contracts,auth-utils,ui}/
│   ├── test/                       # test Node cho legacy/root modules
│   └── app/, src/                  # legacy root app
├── deploy/
│   ├── local/
│   │   ├── docker-compose.yml
│   │   ├── keycloak/realm-core-banking.json
│   │   └── postgres/ (init scripts, nếu có)
│   └── kubernetes/local/           # Deployment/Service/ConfigMap/Secret cho các service
└── docs/architecture/              # tài liệu kiến trúc/ADR/event contracts
```

Ghi chú cấu trúc quan trọng:
- Không có thư mục API gateway hay service registry; giao tiếp service-to-service dùng URL cấu hình tĩnh qua biến môi trường (`*_BASE_URL`).
- Mỗi service có `src/main/java/com/banking/platform/<domain>/{application,domain,persistence,integration,web,config}` theo hướng hexagonal-lite (port/out + Jdbc adapter).
- Migration Flyway nằm trong `src/main/resources/db/migration`; một số service tắt Flyway (`identity`, `party`, `branch`, `corporate`, `transfer`, `identity-provisioner`), số còn lại bật.

---

## 4. Kiến trúc hệ thống

### 4.1 Kiến trúc tổng thể

Hệ thống là **modular monorepo + independently deployable Spring Boot services**, chia sẻ một PostgreSQL instance nhưng **schema-per-service** (không phải database-per-service vật lý). Giao tiếp đồng bộ qua HTTP/REST (với bearer token của người dùng hoặc `client_credentials`), bất đồng bộ qua Kafka chỉ cho một luồng `TransferFailed`.

```mermaid
flowchart TB
    subgraph FE["Frontend Next.js"]
        IB["internet-banking :3000<br/>Auth.js + BFF routes"]
        AP["admin-portal :3001"]
        TP["teller-portal :3002"]
    end

    subgraph EDGE["Edge / Docs"]
        DOCS["api-docs-service :8090<br/>OpenAPI proxy + Swagger UI"]
    end

    subgraph SVC["Backend services"]
        ID["identity-service :8080"]
        PROV["identity-provisioner :8084"]
        PARTY["party-service :8081"]
        BRANCH["branch-service :8082"]
        CORP["corporate-service :8083"]
        ACC["account-service :8085"]
        LED["ledger-service :8086"]
        TRF["transfer-service :8085*"]
        PAY["payment-service :8086*"]
        NOTI["notification-service :8088"]
        AUD["audit-service :8087"]
        REP["reporting-service :8088*"]
    end

    subgraph INFRA["Hạ tầng local"]
        PG[("PostgreSQL 17<br/>schema-per-service")]
        KC["Keycloak 26<br/>realm core-banking"]
        KAFKA["Kafka 3.9<br/>banking.transfer.events.v1"]
    end

    IB -->|OIDC Auth Code + PKCE| KC
    IB -->|Bearer JWT| ACC
    IB -->|Bearer JWT| TRF
    IB -->|Bearer JWT| NOTI
    AP --> KC
    TP --> KC

    PROV -->|REST| PARTY
    PROV -->|REST| ACC
    PROV -->|Admin API| KC
    PROV -->|REST| ID

    TRF -->|user bearer| ID
    TRF -->|user bearer| ACC
    TRF -->|client_credentials ledger-service| LED
    TRF -->|user bearer| CORP
    TRF -->|user bearer| PAY

    ACC -->|client/ledger read| LED
    CORP -->|service/client| ID
    NOTI -->|service| ID
    REP --> PG
    AUD --> PG

    ID --> PG
    PARTY --> PG
    BRANCH --> PG
    CORP --> PG
    ACC --> PG
    LED --> PG
    TRF --> PG
    PAY --> PG
    NOTI --> PG
    AUD --> PG
    REP --> PG
    PROV --> PG

    TRF -->|outbox poller| KAFKA
    KAFKA -->|TransferFailed| NOTI

    DOCS -.->|GET /v3/api-docs| SVC
```

`*` Các port mặc định bị trùng nhau (xem mục 10); Kubernetes đặt `SERVER_PORT` riêng nên trong cluster không xung đột, nhưng chạy local đồng thời sẽ xung đột.

### 4.2 Đặc điểm kiến trúc thực tế

- **Không có API Gateway/Service Discovery/Broker trung tâm cho request đồng bộ**: frontend gọi trực tiếp URL từng service qua BFF route handler; service gọi nhau bằng URL cấu hình qua env (`*_BASE_URL`).
- **Không có DB-per-service vật lý**: tất cả service dùng chung PostgreSQL `core_banking`, tách schema (`identity_schema`, `party_schema`, `branch_schema`, `corporate_schema`, `account_schema`, `ledger_schema`, `transfer_schema`, `payment_schema`, `audit_schema`, `notification_schema`, `reporting_schema`). Một số service truy cập chéo schema (ví dụ `identity-provisioner` thao tác trực tiếp `identity_schema`).
- **Giao tiếp service-to-service**:
  - `transfer-service` → `identity-service` (`IdentityPrincipalClient`) bằng bearer token người dùng.
  - `transfer-service` → `account-service` (`HttpAccountEligibilityClient`) bằng bearer token người dùng.
  - `transfer-service` → `ledger-service` (`HttpLedgerExecutionClient`) bằng `client_credentials` (`ledger-service` client).
  - `transfer-service` → `corporate-service` (`CorporateApprovalClient`) bằng bearer token người dùng.
  - `transfer-service` → `payment-service` (`PaymentSubmissionClient`) bằng bearer token người dùng, **không gửi `Idempotency-Key`**.
  - `account-service` → `ledger-service` (đọc balance) bằng client credentials/role tương ứng.
  - `corporate-service` → `identity-service` (resolve principal) và kiểm tra membership/mandate nội bộ.
  - `notification-service` → `identity-service` (resolve recipient) và đọc/ghi schema của mình.
- **Event-driven architecture**: chỉ có **một** topic Kafka thực tế được dùng trong mã nguồn:
  - Topic: `banking.transfer.events.v1`
  - Producer: `transfer-service` qua transactional outbox (`transfer_schema.transfer_event_outbox`, migration V5), poller `TransferFailedEventPublisher` (`@Scheduled`).
  - Consumer: `notification-service`, group `notification-transfer-failure-v1`, listener `TransferFailedEventListener`.
  - DLT: `banking.transfer.events.v1.DLT`; retry 9 lần, backoff 1s–60s; dedupe bằng inbox/`processed_events`.
- **Transactional Outbox** có ở:
  - `transfer-service`: bảng `transfer_schema.transfer_event_outbox`, poller `TransferFailedEventPublisher`.
  - `payment-service`: outbox submission (`payment_schema`), dispatcher `PaymentSubmissionDispatcher` với `FOR UPDATE SKIP LOCKED` và lease.
  - `notification-service`: delivery outbox (`NotificationDeliveryDispatcher`).
- **Không có Saga/2PC/distributed transaction framework**:
  - Luồng retail transfer gọi ledger HTTP **trong cùng transaction DB** của transfer-service (xem mục 9 & 12 — rủi ro orphan journal / rollback).
  - Luồng corporate transfer gọi corporate-service **trong cùng `@Transactional`** khi tạo approval request.
  - Compensation được xử lý thủ công bằng trạng thái `PROCESSING` + `reconcile` (retail) và `UNRESOLVED`/reconciliation (payment).
- **Service-to-service auth**:
  - Hầu hết service xác thực JWT bằng `NimbusJwtDecoder` custom (issuer, audience, subject).
  - `transfer-service` dùng OAuth2 client `client_credentials` cho ledger call.
  - `identity-provisioner` dùng `@PreAuthorize` cho operator/approver.
  - **Ngoại lệ nghiêm trọng:** `reporting-service` không có `JwtDecoder` bean dù bật `oauth2ResourceServer().jwt()` → sẽ lỗi khởi tạo/runtime; `payment-service` chỉ yêu cầu `authenticated()` cho `/internal/payments/**` (không kiểm tra authority/role).

---

## 5. Trách nhiệm Module/Service

| Service | Trách nhiệm chính | Thành phần chính (bằng chứng) | Trạng thái |
|---|---|---|---|
| `identity-service` | Ánh xạ `(issuer, subject)` → `user_identity` (user_id, party_id, status); lưu grant trực tiếp và role-derived; resolve principal; user directory | `IdentityPrincipalService.resolve`, `IdentityController`, `JdbcIdentityRepository`, migration V1/V3/V4/V5/V9/V10 | IMPLEMENTED |
| `identity-provisioner` | Cấp phát user/role/party/account có maker-checker; retail seed workflow | `ProvisioningController` (`/internal/v1/provisioning`), `RetailSeedController` (`/internal/v1/retail-seeds`), `ProvisioningService`, `RetailSeedService` | IMPLEMENTED (một phần phụ thuộc Keycloak Admin API) |
| `party-service` | CRUD khách hàng cá nhân/tổ chức, reference lookup, retail seed party | `PartyController`, `PartyService`, `RetailSeedPartyController` | IMPLEMENTED |
| `branch-service` | Danh mục chi nhánh; admin cần client role `branch-service:branch-catalog-admin`; đọc qua Identity grant `branch:read` | `BranchController`, `BranchAuthorizationService` | IMPLEMENTED |
| `corporate-service` | Tổ chức, membership, mandate, approval policy, approval request/decision/history; authorization theo claim `corporate_permissions`/`corporate_grants` | `OrganizationAuthorizationService`, `ApprovalWorkflowService`, `JdbcApprovalRepository`, `JdbcApproverEligibilityClient` | IMPLEMENTED (một phần thay đổi chưa commit) |
| `account-service` | Tạo tài khoản có idempotency, kiểm tra party ACTIVE INDIVIDUAL; list/get/balance; block/unblock; mask số tài khoản | `AccountService`, `AccountBalanceService`, `AccountController`, `AccountEligibilityController` | IMPLEMENTED |
| `ledger-service` | Sổ cái VND ghi sổ kép cân bằng, idempotent theo operationKey, advisory lock theo tài khoản debit, đảo bút toán, đủ số dư | `LedgerService`, `JdbcLedgerRepository`, `LedgerController` (`@PreAuthorize`) | IMPLEMENTED |
| `transfer-service` | Retail internal transfer; corporate approval-enforced transfer; payment submission; reconcile; outbox `TransferFailed` | `RetailTransferService`, `ApprovalEnforcedTransferService`, `TransferController`, `ChannelAuthorizationService`, `TransferFailedEventPublisher` | IMPLEMENTED / PARTIAL (corporate execution stub) |
| `payment-service` | Tạo payment liên ngân hàng VND, idempotency, outbox submission, gọi mock provider, ghi outcome, reconcile | `PaymentService`, `PaymentSubmissionDispatcher`, `PaymentReconciliationService`, `MockInterbankProviderAdapter` | PARTIALLY IMPLEMENTED (mock provider) |
| `notification-service` | Nhận `TransferFailed` từ Kafka (dedupe/inbox), tạo notification IN_APP; API inbox/mark-read; delivery outbox | `TransferFailedEventListener`, `NotificationService`, `NotificationDeliveryDispatcher` | IMPLEMENTED |
| `audit-service` | Ghi audit record idempotent theo eventId; tìm kiếm audit; authorization theo claim `audit_permissions`/`audit_grants` | `AuditService`, `AuditAuthorizationService`, `JdbcAuditRepository`, `AuditSecurityConfiguration` | IMPLEMENTED (consumer `processed_events` chưa dùng) |
| `reporting-service` | Truy vấn báo cáo ACCOUNT/TRANSACTION/AUDIT/OPERATIONAL từ projection; export job | `ReportingService`, `ReportingAuthorizationService`, `JdbcReportingRepository`, `ReportingController` | PARTIALLY IMPLEMENTED (export stub; JWT decoder thiếu) |
| `api-docs-service` | Proxy `/specs/{serviceName}` tới `/v3/api-docs` của từng service; Swagger UI | `OpenApiProxyController`, `ApiDocsProperties` | IMPLEMENTED (không auth) |
| `service-template` | Mẫu service | — | IMPLEMENTED (template) |
| `tools/identity-provisioner-cli` | CLI gọi provisioner | module trong reactor | IMPLEMENTED |
| `frontend/apps/internet-banking` | Auth.js Keycloak; BFF route cho accounts, balance, notifications, internal transfers, reconcile | `src/auth.ts`, `src/app/api/**/route.ts`, `src/lib/backend-api.ts` | IMPLEMENTED |
| `frontend/apps/admin-portal` | Capability shell (user directory read-only theo mã nguồn/README) | `src/lib/capabilities.mjs` | PARTIALLY IMPLEMENTED |
| `frontend/apps/teller-portal` | Capability shell | `src/lib/capabilities.mjs` | PARTIALLY IMPLEMENTED |

---

## 6. Kiến trúc Database

### 6.1 Tổng quan

- Một PostgreSQL database `core_banking`, mỗi service sở hữu một schema:
  - `identity_schema` (`identity-service`, `identity-provisioner`)
  - `party_schema`
  - `branch_schema`
  - `corporate_schema`
  - `account_schema`
  - `ledger_schema`
  - `transfer_schema`
  - `payment_schema`
  - `notification_schema`
  - `audit_schema`
  - `reporting_schema`
- Quyền DB theo service/user (migrator/app/provisioner) qua biến môi trường trong `deploy/local/docker-compose.yml`; một số migration `GRANT SELECT ... TO <service>_app`.
- Flyway:
  - Bật: `account`, `ledger`, `payment`, `notification`, `audit`, `reporting`.
  - Tắt: `identity`, `party`, `branch`, `corporate`, `transfer`, `identity-provisioner` (schema được quản lý bởi migration ở service khác hoặc init script/compose; cần xác nhận vận hành — xem câu hỏi 15).
- **Không có foreign key xuyên schema** (vì mỗi service schema riêng); tham chiếu chéo chỉ ở mức ID logic và kiểm tra qua HTTP.

### 6.2 Các bảng chính (theo migration và repository)

**Identity (`identity_schema`)**
- `user_identity(user_id, issuer, subject, party_id, status, created_at)` — unique `(issuer, subject)`.
- `authorization_grant(user_id, permission, scope_type, scope_id, created_at)` — `scope_type` ∈ `SELF|ORGANIZATION|BRANCH`; PK composite.
- Role/permission catalog + role grants (migration V3/V4): role-derived grant; truy vấn resolve là `UNION` giữa grant trực tiếp và grant từ role (lọc ACTIVE, PUBLISHED, time-window), **không có DISTINCT**.
- `provisioning_state` / provisioning request & approval tables (V5).
- `retail_seed_workflow` (V9), cấu hình scoped retail transfer (V10).

**Party / Branch / Corporate**
- `party_schema`: bảng party cá nhân/tổ chức, reference; repository `JdbcPartyRepository`.
- `branch_schema`: bảng branch; `JdbcBranchRepository`.
- `corporate_schema`: `organization`, `membership`, `mandate`, `approval_policy`, `approval_policy_level`, `approval_request`, `approval_decision`, `approval_idempotency` (tên chính xác theo migration/repository). `JdbcApprovalRepository` dùng `SELECT ... FOR UPDATE` cho request/step, kiểm tra maker-checker, eligibility, idempotency.

**Account (`account_schema`)**
- Bảng account (id, party_id, number, currency, status, created_at...) và idempotency table cho create.
- `AccountService.create`: reserve idempotency + create account + complete trong cùng transaction; party phải `ACTIVE` và `INDIVIDUAL`; số tài khoản bị mask trong list.

**Ledger (`ledger_schema`)**
- `journal` (id, transaction_id, operation_key unique, currency, status, actor, correlation_id, created_at...)
- `journal_entry` (journal_id, account_id, side DEBIT/CREDIT, amount)
- `reversal`/unique index đảm bảo một journal chỉ đảo một lần.
- `JdbcLedgerRepository`:
  - `post` idempotent theo `operation_key` (replay trả journal cũ).
  - `pg_advisory_xact_lock` theo tài khoản debit trước khi kiểm tra đủ số dư (`enforceSufficientFunds`).
  - Kiểm tra cân bằng debit = credit, VND, amount > 0 scale ≤ 2 ở `LedgerService.validate`.
  - `reverse` đảo side tất cả entry; unique index chống đảo 2 lần.

**Transfer (`transfer_schema`)**
- Retail transfer record + idempotency + audit (`JdbcRetailTransferRepository`).
- Corporate transfer record + idempotency (`JdbcTransferRepository`).
- `transfer_event_outbox` (V5) cho `TransferFailed` (event_id, transfer_id, transaction_id, recipient_user_id, failure_code, correlation_id, occurred_at, published_at/status...).

**Payment (`payment_schema`)**
- `payment` (payment_id, transfer_id, amount, currency, destination_reference, status, provider_reference, correlation_id, timestamps)
- `payment_idempotency` (key, actor, operation, business_scope, payload_hash, payment_id)
- `payment_outcome` (outcome, outcome_source, provider_reference, correlation_id, ...)
- `payment_submission_outbox` (claim, lease_expires_at, attempts, status...) — `JdbcPaymentRepository` dùng `FOR UPDATE SKIP LOCKED`, `markExpiredSubmissionsForReconciliation`.
- `payment_audit`.

**Notification (`notification_schema`)**
- `notification` (notification_id, notification_key unique, recipient_ref, template_code, channel, status, correlation_id...)
- `notification_inbox` / `processed_events` (event_id dedupe) / `notification_attempt` / delivery outbox.
- `JdbcNotificationRepository.recordTransferFailure` chèn inbox + notification idempotent theo eventId; notification IN_APP được tạo trực tiếp `DELIVERED` (theo mã nguồn service).

**Audit (`audit_schema`)**
- `audit_record` (event_id unique, actor, action, resource, status, metadata, correlation_id, occurred_at...)
- `audit_permissions`/`audit_grants` (hoặc bảng nguồn cho claim? — `AuditAuthorizationService` đọc claim JWT; migration có bảng permission/grant cho phục vụ phát claim) và `processed_events` (tồn tại nhưng chưa có consumer sử dụng).

**Reporting (`reporting_schema`)**
- `report_projections` (projection dữ liệu báo cáo) — `JdbcReportingRepository.findRows`/`findSourceWatermark`.
- `report_export` / `export_job` (export_key unique, status `ACCEPTED`, request params) — `JdbcReportingRepository.findExportByKey/insertExport`.
- `processed_events` (V2) — tồn tại nhưng không có Kafka consumer/listener sử dụng.

### 6.3 Nhận xét DB

- Schema-per-service là ranh giới logic tốt, nhưng dùng chung một database vật lý và một số service đọc/ghi chéo schema (`identity-provisioner` → `identity_schema`) làm giảm tính cô lập.
- Flyway tắt ở nhiều service quan trọng (`identity`, `corporate`, `transfer`) → cần cơ chế migration ngoài Flyway (init script/compose?) chưa thấy rõ trong repo; đây là rủi ro vận hành cần xác nhận.
- Không có cơ chế retention/archival cho outbox, audit, notification; outbox cleanup chưa được kiểm chứng.

---

## 7. Kiến trúc API

### 7.1 Backend endpoints (chính)

| Service | Prefix / endpoint | Ghi chú |
|---|---|---|
| identity | `/v1/identity/me`, `/v1/identity/users`, `/internal/v1/principals`, `/internal/v1/principals/by-user/{userId}`, `/internal/v1/grants...` | `/v1/identity/me` được `permitAll` ở filter nhưng controller vẫn yêu cầu JWT; `/v1/identity/users` cần authority `core-banking-web:user-directory-reader`; `/internal/v1/principals*` cần `identity-principal-resolver` |
| identity-provisioner | `/internal/v1/provisioning` (dry-run, requests, approve, apply), `/internal/v1/retail-seeds` | `@PreAuthorize` operator/approver; retail seed bật bởi `provisioner.retail-seed.enabled` |
| party | `/v1/parties`, `/internal/v1/...` retail seed/reference | Tạo/cập nhật cần JWT + idempotency; đọc/sửa yêu cầu Identity SELF grant khớp partyId; header correlation `X-Correlation-ID` ở controller (lệch filter `X-Correlation-Id`) |
| branch | `/v1/branches` (admin/read) | Admin cần client role `branch-service:branch-catalog-admin`; đọc qua grant `branch:read` |
| corporate | `/v1/organizations`, `.../memberships`, `.../mandates`, `.../approval-policies`, `.../approval-requests`, `.../approval-requests/{id}/decisions`, `/history` | Authorization theo claim `corporate_permissions`/`corporate_grants`; quyết định phê duyệt dùng idempotency header/body tùy chọn |
| account | `/v1/accounts` (POST, GET), `/v1/accounts/{id}`, `/v1/accounts/{id}/balance`, `.../block`, `.../unblock`, `/internal/v1/accounts/{id}/eligibility` | Balance đọc header `X-Correlation-ID` (viết hoa D), các endpoint khác `X-Correlation-Id` |
| ledger | `/internal/ledger/journals` (POST), `.../journals/{id}/reversals`, `.../journals/{id}`, `.../accounts/{id}/balance`, `.../operations/{operationKey}` | `@PreAuthorize` theo authority `ledger-journal-writer`, `ledger-journal-reverser`, `ledger-journal-reader`, `ledger-balance-reader` |
| transfer | `/v1/transfers` (retail internal/corporate), `/v1/transfers/{id}`, `/v1/transfers/{id}/reconcile`, corporate: `/v1/corporate-transfers` (submit/get/refresh-approval/refresh-payment/request-execution/cancel) | Retail yêu cầu `Idempotency-Key`; corporate idempotency tùy chọn; kiểm tra channel/method ở `ChannelAuthorizationService` |
| payment | `/internal/payments` (POST), `/internal/payments/{id}` (GET), `.../{id}/reconcile`, `.../{id}/outcomes` | Chỉ `authenticated()`, không kiểm tra role/authority cho internal endpoints |
| notification | `/internal/notifications` (request/deliver/get/attempts), `/v1/notifications` (inbox/mark-read) | Internal cần `SCOPE_notifications.write`; inbox bind theo Identity userId |
| audit | `/internal/audit/records` (POST), `/v1/audit/records` (search) | Write cần `audit:write`; read cần `audit:read`; tìm kiếm giới hạn 200 |
| reporting | `/v1/reports/{reportType}`, `/v1/reports/{reportType}/exports` | Cần `report:<type>:read` + scope `organizations`/`accounts`/`branches`; export chỉ tạo job `ACCEPTED` |
| api-docs | `/specs/{serviceName}`, Swagger UI `/swagger-ui/**` | Không có security config → mở công khai |

### 7.2 Frontend BFF (internet-banking)

Các route handler server-side trong `frontend/apps/internet-banking/src/app/api/`:
- `accounts/route.ts`
- `accounts/[accountId]/balance/route.ts`
- `notifications/route.ts`, `notifications/[notificationId]/read/route.ts`
- `transfers/internal/route.ts`
- `transfers/internal/[transferId]/route.ts`
- `transfers/internal/[transferId]/reconcile/route.ts`
- `auth/[...nextauth]/route.ts`

Đặc điểm:
- BFF lấy access token từ session phía server (`auth()`), không gửi token xuống browser cho các gọi backend.
- Có validate same-origin và idempotency key cho transfer (`request-validation` tests).
- Gọi backend qua `src/lib/backend-api.ts` với URL cấu hình từ env.
- **Vấn đề bảo mật:** `frontend/apps/internet-banking/src/auth.ts:69` có `console.log("JWT callback called with token:", token, "and account:", account);` → log cả token/access_token/id_token và account ra console server (và có thể log aggregator).

---

## 8. Xác thực & Phân quyền

### 8.1 Xác thực (Authentication)

- **Người dùng cuối**: OIDC Authorization Code + PKCE qua Keycloak realm `core-banking`, client public `core-banking-web` (NextAuth/Auth.js). Session dùng JWT strategy, cookie `internet.authjs.session-token` httpOnly, sameSite lax, secure khi production. Callback `jwt` lưu `accessToken`, `idToken`.
- **Backend resource server**: mỗi service cấu hình `oauth2ResourceServer().jwt(...)`, decoder `NimbusJwtDecoder` kiểm tra:
  - issuer (`KEYCLOAK_ISSUER_URI`)
  - JWK set (`KEYCLOAK_JWK_SET_URI`)
  - audience (`*_TOKEN_AUDIENCE`)
  - subject non-blank
- **Ngoại lệ**:
  - `reporting-service`: `ReportingSecurityConfiguration` gọi `.oauth2ResourceServer(server -> server.jwt(Customizer.withDefaults()))` nhưng **không có `JwtDecoder` bean**, cũng không có `ReportingSecurityProperties` hay `spring.security.oauth2.resourceserver.jwt.*`. `application.yml` có `reporting.security.issuer-uri/jwk-set-uri/audience` nhưng không được bind/tiêu thụ. → khi khởi động/truy cập sẽ thiếu decoder (lỗi context/runtime). Đây là lỗi cấu hình nghiêm trọng.
  - `identity-provisioner`: dùng `@PreAuthorize` operator/approver; cần xác nhận decoder cấu hình (có security config riêng).
  - `api-docs-service`: không có Spring Security config → mở công khai.
- **Service-to-service**:
  - Keycloak realm có client `corporate-party-client`, `transfer-corporate-client` (service account), `identity-provisioner-cli` (public), `core-banking-web` (public auth-code).
  - `core-banking-web` có audience mapper cho identity/account/transfer/notification...; realm không có realm roles.
  - `transfer-service` lấy token `client_credentials` client `transfer-service-ledger-writer` (mặc định) để gọi ledger.

### 8.2 Phân quyền (Authorization) theo service

| Service | Cơ chế | Chi tiết / lỗ hổng |
|---|---|---|
| identity | Identity grant (direct + role-derived) + authority cho user directory/internal | Resolve grant lọc ACTIVE/PUBLISHED/time-window; `UNION` có thể trùng grant (không DISTINCT); `/v1/identity/me` permitAll filter nhưng controller yêu cầu JWT |
| party | JWT + Identity SELF grant + idempotency | Kiểm tra chủ thể khớp partyId; correlation header lệch |
| branch | Client role `branch-service:branch-catalog-admin`; read qua Identity grant `branch:read` | Rõ ràng |
| corporate | Claim `corporate_permissions` (global) & `corporate_grants` (scoped ORGANIZATION) | **`ApprovalWorkflowService.decide` KHÔNG gọi `requireApprovalDecision`** (comment giải thích dựa vào org isolation, active Identity, maker-checker, eligibility role+mandate). Đây là thay đổi trong working tree; tests dùng token không có permission cho checker và vẫn pass. `requireApprovalDecision` tồn tại nhưng dead code. Cần chốt mô hình phân quyền. |
| account | JWT + `AccountAuthorizationService` | **Stale matcher** `"api/accounts/**"` trong `AccountSecurityConfiguration` (thiếu `/` đầu, không khớp `/v1/accounts`), không có tác dụng bảo vệ nhưng phản ánh cấu hình sai; các endpoint `/v1/accounts` vẫn `authenticated()` |
| ledger | `@PreAuthorize` authority (`ledger-journal-writer`...) | **Tin cậy internal caller** — không kiểm tra ownership tài khoản; bất kỳ token có role writer đều ghi sổ được cho account bất kỳ |
| transfer | JWT + `ChannelAuthorizationService` (method/channel) + user bearer tới identity/account/corporate | Kiểm tra account ownership qua identity partyId; ledger call dùng client credentials |
| payment | Chỉ `authenticated()` cho mọi request | **Không kiểm tra authority/role cho `/internal/payments/**`** → bất kỳ token hợp lệ (kể cả user token) có thể submit/record outcome/reconcile payment. Rủi ro cao. |
| notification | Internal cần `SCOPE_notifications.write`; inbox bind Identity userId | Consumer Kafka không cần auth HTTP |
| audit | Claim `audit_permissions`/`audit_grants` | Write `audit:write`, read `audit:read`; idempotent eventId |
| reporting | Claim `report_permissions` (`report:<type>:read`) + scope collections `organizations`/`accounts`/`branches` | **Không có JWT decoder** → auth không hoạt động/không khởi động được; ngoài ra claim scope tin tưởng tuyệt đối JWT |
| api-docs | Không auth | Proxy OpenAPI công khai |

### 8.3 Luồng phân quyền tổng quát

```mermaid
sequenceDiagram
    participant U as User/Browser
    participant KC as Keycloak
    participant FE as internet-banking (BFF)
    participant S as Backend service
    participant ID as identity-service
    participant DB as Service schema

    U->>FE: Login
    FE->>KC: OIDC Auth Code + PKCE
    KC-->>FE: access_token + id_token
    FE->>FE: Auth.js session (JWT cookie)
    U->>FE: Gọi API same-origin
    FE->>S: Bearer access_token
    S->>S: JwtDecoder (issuer/audience/subject)
    alt Service cần Identity grant/principal
        S->>ID: GET /internal/v1/principals (service token)
        ID->>DB: resolve (issuer, subject) + grants
        ID-->>S: userId, partyId, grants
    end
    S->>DB: Kiểm tra authorization cục bộ (claim/role/grant)
    S-->>FE: 200 / 401 / 403
```

---

## 9. Luồng nghiệp vụ (Business Flows)

### 9.1 Chuyển tiền nội bộ bán lẻ (retail internal transfer) — thành công

Bằng chứng: `transfer-service` `TransferController`, `RetailTransferService.submit`, `RetailTransferRepository` (`JdbcRetailTransferRepository`), `HttpLedgerExecutionClient`, `account-service` eligibility, `ledger-service` `LedgerService.post`/`JdbcLedgerRepository`.

```mermaid
sequenceDiagram
    participant C as Client/BFF
    participant T as transfer-service
    participant ID as identity-service
    participant A as account-service
    participant L as ledger-service
    participant DB as transfer_schema

    C->>T: POST /v1/transfers (retail, Idempotency-Key, Bearer)
    T->>T: Validate request (VND, amount>0 scale<=2, src!=dst)
    T->>DB: findReplay(idempotencyKey, actor, businessScope)
    alt Replay tồn tại
        T-->>C: Trả transfer cũ (nếu payload hash khớp) / 409 nếu khác
    end
    T->>ID: GET principal (Bearer user token)
    ID-->>T: userId, partyId (ACTIVE)
    T->>A: GET eligibility source & destination (Bearer user)
    A-->>T: account (partyId, status, currency)
    T->>T: Kiểm tra cả 2 account thuộc partyId, ACTIVE, VND
    T->>DB: insert transfer ACCEPTED + saveIdempotency + audit (trong @Transactional)
    T->>DB: update PROCESSING
    T->>L: POST /internal/ledger/journals (client_credentials, operationKey=Idempotency-Key)
    L->>L: Validate balanced VND, advisory lock debit, check sufficient funds
    L-->>T: journalId POSTED (hoặc replay nếu operationKey đã có)
    T->>DB: update SETTLED + journalId + audit
    T-->>C: 201/200 RetailTransferRecord (SETTLED)
```

- **Transaction boundary**: toàn bộ `RetailTransferService.submit` là `@Transactional` trên DB của transfer-service; lời gọi HTTP tới identity/account/ledger nằm **bên trong** transaction này (rủi ro giữ kết nối DB lâu, và rollback DB sau khi ledger đã post → orphan journal nếu không reconcile; xem mục 12).
- **Idempotency**: bắt buộc `Idempotency-Key`; lưu hash payload; replay trả record cũ nếu khớp, `ConflictException` nếu khác payload.
- **Kiểm tra quyền sở hữu**: source & destination account phải cùng `partyId` của principal; cả hai ACTIVE và VND. (Chuyển tiền cho người khác không được hỗ trợ trong retail internal flow hiện tại.)
- **Ghi sổ**: operationKey = idempotencyKey; ledger idempotent theo operationKey; kiểm tra đủ số dư bằng advisory lock theo tài khoản debit.

### 9.2 Retail transfer — thất bại do không đủ số dư → outbox → Kafka → notification

```mermaid
sequenceDiagram
    participant T as transfer-service
    participant L as ledger-service
    participant DB as transfer_schema
    participant P as TransferFailedEventPublisher (@Scheduled)
    participant K as Kafka
    participant N as notification-service
    participant NDB as notification_schema

    T->>L: POST journal
    L-->>T: 422 Unprocessable (InsufficientFunds)
    T->>DB: markFailed(FAILED, failureCode=INSUFFICIENT_FUNDS)
    T->>DB: audit LEDGER_POST FAILED
    alt actorUserId có giá trị
        T->>DB: insertTransferFailedEvent(outbox) (cùng @Transactional)
    else actorUserId null
        T->>T: log warn, không queue notification
    end
    T-->>C: RetailTransferRecord FAILED
    loop Poller
        P->>DB: claim unpublished outbox events
        P->>K: publish banking.transfer.events.v1 (TransferFailed v1)
        P->>DB: mark published
    end
    K-->>N: TransferFailedEventListener.receive(payload)
    N->>N: validate schema v1, eventType, failureCode=INSUFFICIENT_FUNDS
    N->>NDB: recordTransferFailure(eventId dedupe + inbox + notification IN_APP DELIVERED)
```

- **Outbox**: `transfer_schema.transfer_event_outbox` (migration V5); publisher `TransferFailedEventPublisher` chạy theo `@Scheduled`, có `@ConditionalOnProperty(transfer.events.outbox.enabled, matchIfMissing=true)`. Producer cấu hình `acks=all`, `max.block.ms=5000`.
- **Kafka**: topic `banking.transfer.events.v1`; consumer group `notification-transfer-failure-v1`; auto-offset-reset earliest; manual ack (`ack-mode: record`); retry 9 lần, backoff 1s–60s; DLT `banking.transfer.events.v1.DLT`.
- **Chỉ notify khi `failureCode=INSUFFICIENT_FUNDS`**: listener/NotificationService validate chỉ chấp nhận `INSUFFICIENT_FUNDS`; các lỗi khác (`LEDGER_REJECTED`, validation, transport) không tạo event.
- **Các nhánh lỗi khác**:
  - `HttpClientErrorException` khác 422 → `FAILED` với `failureCode=LEDGER_REJECTED`, **không** queue notification.
  - `ResourceAccessException` / `HttpServerErrorException` / `RestClientException` khác → `keepProcessing` (giữ `PROCESSING`, audit, log warn), trả record PROCESSING.
  - `DuplicateKeyException` → trả transfer hiện tại (best-effort).
  - **Concurrency caveat**: nếu insert idempotency trùng xảy ra đồng thời, exception có thể phát sinh trước `try` block → có thể trả 500 thay vì replay (xem mục 12).

### 9.3 Retail transfer — reconcile khi kết quả ledger mơ hồ

Bằng chứng: `RetailTransferService.reconcile`, `retryLedgerPost`, `settle`, `fail`, `JdbcRetailTransferRepository.findIdempotencyKey`, `HttpLedgerExecutionClient.getByOperationKey`.

```mermaid
sequenceDiagram
    participant C as Client/BFF
    participant T as transfer-service
    participant DB as transfer_schema
    participant L as ledger-service

    C->>T: POST /v1/transfers/{id}/reconcile
    T->>DB: get transfer (chỉ xử lý nếu status=PROCESSING)
    T->>DB: findIdempotencyKey(transferId)
    T->>L: GET /internal/ledger/operations/{operationKey}
    alt Journal đã POSTED
        L-->>T: journalId, status POSTED
        T->>DB: update SETTLED + audit LEDGER_RECONCILE
    else 404 NotFound
        T->>L: POST journal lại (cùng operationKey)
        alt Thành công
            T->>DB: SETTLED
        else 422 InsufficientFunds
            T->>DB: FAILED + outbox TransferFailed
        else 4xx khác
            T->>DB: FAILED (LEDGER_REJECTED, không notify)
        end
    else 5xx/timeout
        T-->>C: Giữ PROCESSING
    end
```

- **Hạn chế**: reconcile không kiểm tra ownership của người gọi (chỉ kiểm tra actor? controller xem xét); retry có thể lặp vô hạn nếu ledger liên tục lỗi; `retryLedgerPost` khi 422 mới ghi `TransferFailed` (cần actorUserId lấy từ DB).

### 9.4 Tra cứu số dư tài khoản

Bằng chứng: `account-service` `AccountController.balance` → `AccountBalanceService.getBalance` → ledger client; `ledger-service` `LedgerController.balance`/`LedgerService.balance`; frontend BFF `api/accounts/[accountId]/balance/route.ts`.

```mermaid
sequenceDiagram
    participant FE as internet-banking BFF
    participant A as account-service
    participant L as ledger-service
    participant DB as ledger_schema

    FE->>A: GET /v1/accounts/{id}/balance (Bearer, X-Correlation-ID)
    A->>A: AccountAuthorizationService kiểm tra quyền đọc account
    A->>L: GET /internal/ledger/accounts/{id}/balance (service token)
    L->>DB: tổng hợp entries
    L-->>A: BalanceResponse (amount, currency, asOf)
    A->>A: Validate ownership, currency VND, scale, asOf
    A-->>FE: AccountBalanceResponse
```

- **Lỗi correlation header**: `AccountController.balance` đọc `X-Correlation-ID` trong khi các endpoint khác và frontend/filter dùng `X-Correlation-Id` → correlationId bị mất/`none`.
- Account list mask số tài khoản; balance validate response ledger (currency/scale/asOf/ownership).

### 9.5 Corporate approval-enforced transfer (working tree hiện tại)

Bằng chứng: `transfer-service` `ApprovalEnforcedTransferService`, `CorporateApprovalClient`, `PaymentSubmissionClient`, `DeferredExecutionAdapter`; `corporate-service` `ApprovalWorkflowService`, `OrganizationAuthorizationService`, `JdbcApprovalRepository`, `JdbcApproverEligibilityClient`, `ApprovalDecisionController`.

```mermaid
sequenceDiagram
    participant C as Client/BFF
    participant T as transfer-service
    participant CORP as corporate-service
    participant CDB as corporate_schema
    participant ID as identity-service
    participant PAY as payment-service

    C->>T: POST /v1/corporate-transfers (Bearer, idempotency optional)
    T->>T: payloadHash; replay nếu idempotency có
    T->>CORP: createRequest(orgId, operationType, operationReference, Bearer)
    CORP->>CORP: requireApprovalRequestSubmission(jwt, orgId) (claim corporate_grants)
    CORP->>ID: resolve active principal
    CORP->>CDB: create approval request + policy snapshot
    CORP-->>T: approvalId, status, policyVersion
    T->>T: insert TransferRecord (status mapping APPROVED/REJECTED/PENDING_APPROVAL)
    alt approvalStatus=APPROVED & operationType=INTERBANK & payment client có
        T->>PAY: POST /internal/payments (Bearer; KHÔNG có Idempotency-Key)
        PAY-->>T: paymentId, status (PENDING_SUBMISSION/UNRESOLVED)
        T->>T: update paymentId + status PENDING_INTERBANK/UNRESOLVED_INTERBANK
    end

    Note over C,CORP: Approver quyết định
    C->>CORP: POST /v1/organizations/{org}/approval-requests/{id}/decisions
    CORP->>CORP: decide(): validate decision/reason/idempotency
    CORP->>CORP: KHÔNG gọi requireApprovalDecision (chỉ comment)
    CORP->>ID: resolve active principal (actorUserId)
    CORP->>CDB: decide (FOR UPDATE, maker-checker, eligibility role+mandate, idempotency)
    CORP-->>C: ApprovalDecisionResponse

    C->>T: POST /v1/corporate-transfers/{id}/refresh-approval
    T->>CORP: getRequest
    T->>T: updateApproval status (KHÔNG tự submit payment)
    C->>T: POST /v1/corporate-transfers/{id}/refresh-payment
    T->>PAY: GET payment
    T->>T: map status SETTLED/FAILED/UNRESOLVED/PENDING
    C->>T: POST /v1/corporate-transfers/{id}/request-execution
    T->>T: executionAdapter.requestExecution -> DeferredExecutionAdapter ném UnsupportedOperationException
```

- **Transaction boundary**: `ApprovalEnforcedTransferService.submit` `@Transactional` gọi HTTP tới corporate-service bên trong transaction; nếu corporate tạo request thành công nhưng DB transfer rollback → approval request mồ côi (không có compensation).
- **Quyết định phê duyệt**:
  - `ApprovalWorkflowService.decide` (working tree) không gọi `authorization.requireApprovalDecision`; comment nêu authorization dựa vào org isolation, active Identity, maker-checker, eligibility (role + mandate) trong `JdbcApprovalRepository`.
  - `JdbcApprovalRepository` khóa request bằng `FOR UPDATE`, kiểm tra người phê duyệt không phải maker, đúng cấp hiện tại, membership/mandate còn hiệu lực, lưu idempotency; tests integration dùng token không có permission cho checker và kỳ vọng thành công.
  - Rủi ro: nếu claim-based permission là mô hình chuẩn, việc bỏ check có thể cho phép user không có quyền `approval-request:decide` nhưng là member hợp lệ phê duyệt; ngược lại nếu mô hình dựa vào membership/mandate thì `requireApprovalDecision` là dead code gây nhầm lẫn. Cần developer xác nhận.
- **Khoảng trống chức năng**:
  - `refreshApproval` chỉ cập nhật trạng thái, **không** trigger payment submission khi approval chuyển sang APPROVED; client phải gọi endpoint riêng nhưng không có endpoint submit lại payment cho corporate transfer (chỉ `submit` lúc tạo nếu đã APPROVED ngay, hoặc `requestExecution` dùng stub).
  - `requestExecution` dùng `DeferredExecutionAdapter` ném `UnsupportedOperationException`; `cancel` cũng ném `UnsupportedOperationException` (trừ trạng thái REJECTED/EXECUTION_REQUESTED → 409).
  - `PaymentSubmissionClient` không gửi `Idempotency-Key` → payment submit có thể tạo trùng nếu retry (dù `PaymentService` có idempotency nếu có key).
  - `ApprovalEnforcedTransferService.submit` biến `status` khai báo nhưng không dùng (`TransferStatus status = status(...)` thừa).
  - Payment status `UNRESOLVED` → transfer `UNRESOLVED_INTERBANK`; `PENDING_SUBMISSION` → `PENDING_INTERBANK`.

### 9.6 Payment outbox & reconciliation (mock provider)

Bằng chứng: `PaymentService`, `PaymentSubmissionDispatcher`, `PaymentReconciliationService`, `MockInterbankProviderAdapter`, `JdbcPaymentRepository`.

```mermaid
sequenceDiagram
    participant T as transfer-service
    participant P as payment-service
    participant DB as payment_schema
    participant D as PaymentSubmissionDispatcher
    participant M as MockInterbankProviderAdapter

    T->>P: POST /internal/payments (Bearer, transferId, amount, currency VND)
    P->>P: Validate VND; idempotency nếu có key
    P->>DB: insert payment PENDING_SUBMISSION + audit + enqueueSubmission
    P-->>T: PaymentRecord
    loop @Scheduled poll
        D->>DB: markExpiredSubmissionsForReconciliation(now)
        D->>DB: claimNextSubmission (SKIP LOCKED, lease)
        D->>M: provider.submit(paymentId, destinationRef, amount, currency, correlationId)
        alt PENDING_SUBMISSION
            M-->>D: PENDING_SUBMISSION
            D->>DB: recordSubmissionResult PENDING_SUBMISSION
        else FAILED / UNRESOLVED
            M-->>D: status + providerReference
            D->>DB: recordSubmissionResult FAILED/UNRESOLVED + outcomeSource
        else Exception
            D->>DB: recordSubmissionResult UNRESOLVED (PROVIDER_SUBMISSION_OUTCOME_UNKNOWN)
        end
    end
    Note over D,DB: Lease hết hạn -> UNRESOLVED/RECONCILIATION_REQUIRED
    T->>P: POST /internal/payments/{id}/reconcile
    P->>M: provider.query(...)
    M-->>P: outcome
    P->>DB: recordOutcome (SETTLED/FAILED/UNRESOLVED, cần outcomeSource)
```

- **Outbox DB polling**, không dùng Kafka.
- **Idempotency**: nếu có `Idempotency-Key` thì lưu hash payload; replay/conflict. Tuy nhiên `transfer-service` không gửi header này.
- **Outcome**: `recordOutcome` chặn thay đổi outcome terminal (`SETTLED`/`FAILED`) trừ duplicate; yêu cầu `outcomeSource` cho SETTLED/FAILED/UNRESOLVED; `resolveSubmission` khi terminal.
- **Bảo mật**: `/internal/payments/**` chỉ `authenticated()` — bất kỳ token hợp lệ nào cũng gọi được submit/outcome/reconcile (xem mục 13).
- **Mock provider**: `MockInterbankProviderAdapter` map TIMEOUT→UNRESOLVED, REJECT→FAILED, else PENDING_SUBMISSION.

### 9.7 Identity provisioning & retail seed (tóm tắt)

Bằng chứng: `identity-provisioner` `ProvisioningController`, `ProvisioningService`, `RetailSeedController`, `RetailSeedService`, `RetailSeedAuditService`; `party-service` `RetailSeedPartyController`; `account-service` `RetailSeedAccountController`; `identity-service` migrations V9/V10; `tools/identity-provisioner-cli`.

- Provisioning API `/internal/v1/provisioning`: dry-run/request/approve/apply với `@PreAuthorize` operator/approver; tách nhiệm vụ maker-checker.
- Retail seed API `/internal/v1/retail-seeds` (bật bởi `provisioner.retail-seed.enabled`): điều phối tạo Party → Account → Keycloak user/role → Identity role request; có idempotency và trạng thái partial; dùng mã cố định `DEMO-CUST-001`, `DEMO-ACC-CUST-001`, `DEMO-ACC-CUST-002`.
- Provisioner truy cập trực tiếp `identity_schema` (cùng DB) và gọi REST tới party/account/Keycloak Admin API.
- Rủi ro: tạo nhiều hệ thống không có distributed transaction; partial failure cần retry/idempotency; phụ thuộc Keycloak Admin API credentials (không kiểm chứng runtime).

---

## 10. Hạ tầng & Triển khai

### 10.1 Local (Docker Compose)

`deploy/local/docker-compose.yml`:
- PostgreSQL `postgres:17.12`, database `core_banking`, user/superuser + mật khẩu per service lấy từ `deploy/local/.env` (bắt buộc có biến, không hardcode secret trong compose).
- Keycloak `26.1.3`, import realm `deploy/local/keycloak/realm-core-banking.json`.
- Kafka `3.9.0`.
- Các service chạy ngoài compose hoặc profile riêng (cần xác nhận; compose chủ yếu hạ tầng).

### 10.2 Kubernetes local

`deploy/kubernetes/local/`:
- Deployment/Service cho: identity, party, branch, corporate, account, ledger, transfer, payment, audit, notification, reporting, api-docs.
- **Không có manifest cho frontend** và **không có identity-provisioner**.
- Hạ tầng ngoài (Postgres, Keycloak, Kafka) trỏ về `host.minikube.internal`.
- `runtime-config.yaml` (ConfigMap `core-banking-runtime`) chứa URL service (`PAYMENT_BASE_URL`, ...), issuer/JWK, topic...
- Mỗi deployment có `startupProbe`/`livenessProbe`/`readinessProbe` gọi `/actuator/health/liveness|readiness`; `securityContext` `runAsNonRoot`, `runAsUser: 10001`, drop ALL capabilities.
- `SERVER_PORT` được set riêng trong deployment (ví dụ reporting 8088) nên tránh trùng port mặc định trong cluster.

### 10.3 Dockerfile

- Multi-stage build; copy jar; `USER 10001`.
- **Sai lệch**: `branch-service` và `corporate-service` Dockerfile `EXPOSE 8080` dù port mặc định trong `application.yml` là 8082/8083; Kubernetes set `SERVER_PORT` nên không lỗi trong cluster nhưng gây nhầm lẫn khi chạy local/`docker run`.
- `party-service` Dockerfile copy `target/party-service.jar` thành `app.jar`, chạy `USER 10001`.

### 10.4 Port mặc định & xung đột

| Service | Default port (`application.yml`) | Ghi chú |
|---|---|---|
| identity | 8080 | |
| party | 8081 | |
| branch | 8082 | Dockerfile EXPOSE 8080 |
| corporate | 8083 | Dockerfile EXPOSE 8080 |
| identity-provisioner | 8084 | |
| account | 8085 | **trùng transfer** |
| ledger | 8086 | **trùng payment** |
| transfer | 8085 | **trùng account** |
| payment | 8086 | **trùng ledger** |
| audit | 8087 | |
| notification | 8088 | **trùng reporting** |
| reporting | 8088 | **trùng notification** |
| api-docs | 8090 | |

Chạy đồng thời tất cả service local bằng port mặc định sẽ xung đột 3 cặp; `api-docs-service/application.yml` cũng trỏ mặc định transfer→8085 (account), payment→8086 (ledger) nên OpenAPI proxy có thể lấy nhầm spec khi chạy local không set env.

### 10.5 CI/CD

`.github/workflows/ci.yml`:
- `secret-scan` (gitleaks, full history).
- Job `service-template` và từng service: Java 21, `./mvnw -f services/<svc>/pom.xml verify`.
- Build toàn bộ reactor.
- Build container image (Docker build) cho service.
- Smoke test chỉ `api-docs` health/metrics qua `.github/scripts/workspace-smoke.sh`.
- **Không có job frontend** (lint/typecheck/test/build) dù frontend có test Node (`frontend/test/*.test.mjs`, `frontend/apps/*/test`, `frontend/packages/*/test`).
- Không có deployment job (chỉ CI).

---

## 11. Chiến lược kiểm thử

### 11.1 Test backend (Maven)

Số file test Java theo module (đếm từ `src/test`):

| Module | Số file test |
|---|---|
| account-service | 6 |
| api-docs-service | 1 |
| audit-service | 4 |
| branch-service | 4 |
| corporate-service | 4 |
| identity-provisioner | 6 |
| identity-service | 6 |
| ledger-service | 4 |
| notification-service | 5 |
| party-service | 3 |
| payment-service | 5 |
| reporting-service | 3 |
| service-template | 4 |
| transfer-service | 10 |
| identity-provisioner-cli | 4 |

Nội dung đáng chú ý (theo tên/class đã đọc):
- **Corporate integration tests**: sequential approvals, maker self-approval rejection, rejection terminal, decision idempotency replay/conflict, later-level ordering, inactive membership/mandate, policy schema constraints; tests dùng token rỗng permission cho checker và kỳ vọng thành công (phản ánh quyết định bỏ `requireApprovalDecision`).
- **Transfer tests**: retail transfer validation/idempotency, reconcile, ledger failure, corporate approval enforcement, channel authorization.
- **Ledger tests**: balanced journal, insufficient funds, operation-key idempotency, reversal.
- **Payment tests**: idempotency, outcome, outbox dispatcher lease/reconcile.
- **Notification tests**: Kafka listener schema validation, dedupe/inbox.
- **Identity tests**: principal resolution, grants.
- **Audit/Reporting tests**: authorization claim checks, idempotency/search/export validation.

Hạn chế:
- Chưa thấy test contract giữa services (WireMock/Testcontainers cho Kafka/Postgres/Keycloak?) — cần xác nhận chi tiết từng file test; nhiều test có thể dùng mock repository.
- Không có test xuyên service end-to-end (retail transfer → ledger → Kafka → notification) trong CI.
- Không có test cho `ReportingSecurityConfiguration` thiếu `JwtDecoder` (sẽ phát hiện nếu chạy context test).
- Không có test frontend trong CI.

### 11.2 Test frontend

18 file test Node:
- `frontend/apps/admin-portal/test/capabilities.test.mjs`
- `frontend/apps/internet-banking/test/request-validation.test.mjs`
- `frontend/apps/teller-portal/test/capabilities.test.mjs`
- `frontend/packages/api-contracts/test/contracts.test.mjs`
- `frontend/packages/auth-utils/test/{keycloak-logout,secure-url}.test.mjs`
- `frontend/test/{account-api,identity-access-presentation,identity-api,identity-directory-api,keycloak-client,keycloak-logout,navigation,notification-api,secure-url,transfer-api,transfer-presentation,transfer-route}.test.mjs`

Chạy bằng `node --test` (script `test` trong `frontend/package.json` và từng workspace). **Không được chạy trong CI**.

---

## 12. Phát hiện Chất lượng mã nguồn (Code Quality Findings)

Phân loại: CRITICAL / HIGH / MEDIUM / LOW.

| # | Mức độ | Vấn đề | Bằng chứng | Tác động |
|---|---|---|---|---|
| Q1 | **HIGH** | Gọi HTTP (identity/account/ledger/corporate/payment) bên trong `@Transactional` DB của transfer-service | `RetailTransferService.submit` (`@Transactional`), `ApprovalEnforcedTransferService.submit` (`@Transactional`) | Giữ DB connection/transaction lâu; nếu DB rollback sau khi ledger post → orphan journal (chỉ recover qua reconcile nếu client gọi); nếu corporate tạo approval xong nhưng transfer rollback → approval request mồ côi; transaction isolation/lock lâu |
| Q2 | **HIGH** | Corporate transfer execution/cancel là stub; refreshApproval không submit payment | `DeferredExecutionAdapter.requestExecution` ném `UnsupportedOperationException`; `ApprovalEnforcedTransferService.cancel` ném `UnsupportedOperationException`; `refreshApproval` chỉ `updateApproval` | Luồng doanh nghiệp không hoàn tất được end-to-end; trạng thái APPROVED không tự chuyển sang payment nếu không phải INTERBANK tại thời điểm submit |
| Q3 | **MEDIUM** | Idempotency race ở retail transfer có thể trả 500 | `RetailTransferService.submit`: `repository.insert`/`saveIdempotency` nằm ngoài `try` bắt `DuplicateKeyException` | Hai request đồng thời cùng Idempotency-Key có thể gây 500 thay vì replay/409 |
| Q4 | **MEDIUM** | Lệch tên header correlation giữa các controller/filter | `AccountController.balance` dùng `X-Correlation-ID`, các endpoint khác `X-Correlation-Id`; `PartyController` `X-Correlation-ID`; `PaymentController.correlationId` đọc request attribute `"X-Correlation-Id"` (có thể chưa được filter set) | Mất correlationId trong log/audit, khó trace |
| Q5 | **MEDIUM** | Stale security matcher `"api/accounts/**"` trong `AccountSecurityConfiguration` | `requestMatchers(..., "api/accounts/**").permitAll()` (thiếu `/` đầu) | Không khớp `/v1/accounts` nhưng phản ánh cấu hình sai; nếu sau này có path `api/accounts` sẽ vô tình permitAll |
| Q6 | **MEDIUM** | `processed_events` không được dùng ở audit/reporting | Migration tạo bảng `processed_events` ở `audit-service`, `reporting-service` (V2); không tìm thấy Kafka listener/consumer | Dead schema gây nhầm lưỡng; nếu kỳ vọng EDA cho audit/reporting thì chưa triển khai |
| Q7 | **MEDIUM** | Reporting export chỉ tạo job `ACCEPTED`, không có worker | `ReportingService.export` → `repository.insertExport`; không có scheduler/worker sinh file | Chức năng export chưa hoàn chỉnh |
| Q8 | **MEDIUM** | Port mặc định trùng nhau; Dockerfile EXPOSE sai | account/transfer 8085, ledger/payment 8086, notification/reporting 8088; branch/corporate Dockerfile EXPOSE 8080 | Xung đột khi chạy local; tài liệu/ops dễ nhầm |
| Q9 | **MEDIUM** | `reporting-service` không có `JwtDecoder` bean dù bật `oauth2ResourceServer().jwt()`; `reporting.security.*` không được bind | `ReportingSecurityConfiguration`, `application.yml` | Service không khởi động được hoặc mọi request 401/không decode được token (xem Security) |
| Q10 | **MEDIUM** | `identity-service` grant query dùng `UNION` không `DISTINCT` | `IdentityPrincipalService`/repository query | Có thể trả grant trùng lặp (direct + role-derived trùng permission/scope) → phình payload/khó so sánh |
| Q11 | **HIGH** | `AccountAuthorizationService.requireManage` dùng `scopeType = "ACCOUNT"` nhưng migration V1 chỉ có `SELF|ORGANIZATION|BRANCH` *(updated)* | `AccountAuthorizationService.java:hasGrant(..., "account:manage", "ACCOUNT", account.accountId())` vs `V1__create_identity_mapping_and_grants.sql: scope_type IN ('SELF', 'ORGANIZATION', 'BRANCH')`; permission catalog V4 ghi `account:manage` là `PENDING_IMPLEMENTATION` | Không có grant nào có `scope_type='ACCOUNT'` trong DB → `requireManage` luôn từ chối (AccessDenied) cho bất kỳ caller nào; endpoint block/unblock hiện tại không dùng được nếu không có migration thêm scope_type `ACCOUNT`. Cần xác nhận xem có migration riêng thêm CHECK constraint này hoặc đây là lỗi chưa phát hiện. |
| Q12 | **LOW** | Code thừa/biến không dùng | `ApprovalEnforcedTransferService.submit`: `TransferStatus status = status(...)` không dùng; `TransferFailedEventListener` parse JSON thủ công; `ApprovalWorkflowService.decide` dead `requireApprovalDecision` | Duy trì code khó |
| Q12 | **LOW** | Code thừa/biến không dùng | `ApprovalEnforcedTransferService.submit`: `TransferStatus status = status(...)` không dùng; `TransferFailedEventListener` parse JSON thủ công; `ApprovalWorkflowService.decide` dead `requireApprovalDecision` | Duy trì code khó |
| Q13 | **LOW** | Flyway tắt ở nhiều service nhưng schema vẫn cần migration | `identity`, `party`, `branch`, `corporate`, `transfer` `flyway.enabled: false` | Phụ thuộc quy trình migration ngoài; dễ lệch schema giữa môi trường |
| Q14 | **LOW** | Frontend test không có trong CI | `.github/workflows/ci.yml` không có job npm | Regression frontend không được phát hiện |
| Q15 | **LOW** | Tài liệu và code lệch (docs nói Phase 2, một số phần deferred) | `docs/architecture/*`, README vs working tree | Cần đồng bộ tài liệu |

---

## 13. Phát hiện Bảo mật (Security Findings)

| # | Mức độ | Vấn đề | Bằng chứng | Tác động / Khuyến nghị |
|---|---|---|---|---|
| S1 | **CRITICAL** | `reporting-service` thiếu `JwtDecoder` bean và không bind `reporting.security.*`; `ReportingSecurityConfiguration` chỉ gọi `.jwt(Customizer.withDefaults())` | `ReportingSecurityConfiguration.java`, `reporting-service/application.yml`, `deploy/kubernetes/local/reporting-service.yaml` (chỉ có `REPORTING_TOKEN_AUDIENCE`, datasource, port; thiếu issuer/JWK) | Không xác thực được JWT (hoặc fail startup). Cần thêm `ReportingSecurityProperties` + `JwtDecoder` (issuer/audience/subject) và env `KEYCLOAK_ISSUER_URI`/`KEYCLOAK_JWK_SET_URI` trong deploy; viết test context. |
| S2 | **CRITICAL** | `/internal/payments/**` chỉ `authenticated()`, không authority/role check | `PaymentSecurityConfiguration.java` (`anyRequest().authenticated()`), `PaymentController` (submit/get/reconcile/outcomes) | Bất kỳ user token hợp lệ nào cũng có thể tạo payment, ghi outcome SETTLED/FAILED, reconcile → gian lận/ghi đè kết quả thanh toán. Cần yêu cầu authority/scope cụ thể (ví dụ `payment:internal-write`) hoặc chỉ cho client `transfer-service` và kiểm tra actor/ownership. |
| S3 | **HIGH** | `console.log` token/account trong Auth.js callback | `frontend/apps/internet-banking/src/auth.ts:69` | Lộ access_token/id_token/refresh? (account object) ra log server, log collector; cần xóa ngay. |
| S4 | **HIGH** | Ledger tin cậy internal caller, không kiểm tra ownership tài khoản | `LedgerController` chỉ `@PreAuthorize` theo authority; `LedgerService`/`JdbcLedgerRepository` không kiểm tra account thuộc party nào | Token có `ledger-journal-writer` (hoặc lộ client secret) có thể ghi sổ/đảo bút toán cho bất kỳ account nào. Cần ràng buộc service caller + kiểm tra account ownership/eligibility hoặc ký request. |
| S5 | **HIGH** | Corporate `decide` không kiểm tra claim `approval-request:decide` (dead `requireApprovalDecision`) | `ApprovalWorkflowService.decide` comment; `OrganizationAuthorizationService.requireApprovalDecision` không được gọi; tests checker token rỗng permission vẫn pass | Nếu mô hình phân quyền yêu cầu claim, user không có quyền phê duyệt nhưng là member/mandate hợp lệ vẫn phê duyệt được. Cần xác nhận và thống nhất mô hình (claim vs membership/mandate), nếu claim là chuẩn thì gọi lại `requireApprovalDecision`. |
| S6 | **HIGH** | `AccountAuthorizationService.requireManage` dùng `scopeType="ACCOUNT"` không tồn tại trong DB *(updated)* | `AccountAuthorizationService.java`, `V1__create_identity_mapping_and_grants.sql` CHECK constraint; permission `account:manage` → `PENDING_IMPLEMENTATION` trong V4 | Mọi request block/unblock account sẽ bị `AccessDenied` vì không có grant nào có `scope_type='ACCOUNT'`. Cần thêm scope type hoặc chuyển sang scope type đã có. |
| S7 | **MEDIUM** | `api-docs-service` không có security, proxy OpenAPI công khai | `OpenApiProxyController` `/specs/{serviceName}`; không có SecurityConfiguration | Lộ metadata API/schema nội bộ; có thể SSRF nếu `serviceName`/URL cấu hình bị kiểm soát? (`services` map cố định từ properties, chỉ tra cứu key nên SSRF hạn chế) — vẫn nên bảo vệ hoặc giới hạn mạng nội bộ. |
| S8 | **MEDIUM** | `AccountSecurityConfiguration` permitAll matcher sai `"api/accounts/**"` | `AccountSecurityConfiguration.java` | Cấu hình dễ gây hiểu nhầm; nếu có route tương lai sẽ hở. Sửa thành matcher chính xác hoặc bỏ. |
| S9 | **MEDIUM** | `PaymentController` correlationId đọc request attribute `"X-Correlation-Id"` (có thể không được set) | `PaymentController.correlationId` | Correlation/audit rỗng, khó điều tra gian lận; nên đọc header/filter attribute đúng chuẩn. |
| S10 | **MEDIUM** | Thiếu `Idempotency-Key` khi transfer gọi payment | `PaymentSubmissionClient.submit` không set header | Có thể tạo payment trùng khi retry; `PaymentService` chỉ idempotent nếu có key. |
| S11 | **MEDIUM** | Keycloak realm không có realm roles; audience mapper phân tán; client public `identity-provisioner-cli` | `deploy/local/keycloak/realm-core-banking.json` | Cần rà soát cấp phát authority/role thực tế; public client phải được bảo vệ (PKCE, không secret) và giới hạn sử dụng. |
| S12 | **LOW** | `identity-service` `/v1/identity/me` permitAll ở filter nhưng controller yêu cầu JWT; grant query trùng lặp | `IdentitySecurityConfiguration`, `IdentityPrincipalService` | Không phải lỗ hổng trực tiếp nhưng cấu hình gây khó hiểu; trùng grant làm payload phình. |
| S13 | **LOW** | Outbox/polling không thấy cơ chế dọn dữ liệu cũ; audit search cap 200 | `JdbcAuditRepository`, outbox repositories | Nguy cơ phình bảng, hiệu năng; không phải lỗ hổng trực tiếp. |

---

## 14. Nợ kỹ thuật (Technical Debt)

1. **Thiếu gateway/service discovery**: gọi trực tiếp URL cấu hình tĩnh; không có rate limiting, retry/circuit breaker chuẩn (chỉ bắt exception thủ công trong transfer), không có distributed tracing (correlationId không thống nhất — xem Q4).
2. **Transaction boundary sai trong orchestration**: gọi HTTP trong `@Transactional` (Q1) là nợ kiến trúc lớn; cần chuyển sang state machine/outbox hoặc tách transaction + compensation (Saga).
3. **Corporate flow dở dang**: execution adapter stub, cancel unsupported, refreshApproval không trigger payment; payment submission không idempotent key; cần hoàn thiện hoặc gỡ khỏi API công khai.
4. **Reporting dở dang + security gap**: export worker chưa có; JWT decoder chưa cấu hình; `processed_events` chưa dùng; chưa có consumer projection (nếu thiết kế EDA).
5. **DB migration không đồng nhất**: nhiều service tắt Flyway; chưa có migration runner tập trung; cần xác nhận cách tạo schema (compose init?).
6. **Schema-per-service nhưng dùng chung DB**: ranh giới vật lý yếu; `identity-provisioner` truy cập trực tiếp `identity_schema`; khó scale/tách DB sau này.
7. **Kiểm thử**: nhiều unit/integration test nhưng thiếu E2E xuyên service, thiếu Testcontainers (cần xác nhận), frontend tests không chạy CI, smoke test chỉ api-docs.
8. **Quan sát vận hành**: correlationId lệch tên; `PaymentController` đọc attribute có thể rỗng; chưa thấy tracing/metrics nghiệp vụ ngoài actuator health.
9. **Port/Dockerfile/deploy**: port trùng, EXPOSE sai, k8s thiếu frontend & provisioner; chưa có manifest production/Helm.
10. **Chất lượng code nhỏ**: biến thừa, dead method (`requireApprovalDecision`), parse JSON thủ công, hardcoded demo codes trong retail seed.
11. **Tài liệu**: docs kiến trúc mô tả nhiều phần OPEN/Phase 2 trong khi code đã có thêm; cần đồng bộ với working tree.

---

## 15. Câu hỏi cần Developer xác nhận

1. **Mô hình phân quyền corporate decision**: `ApprovalWorkflowService.decide` hiện không gọi `requireApprovalDecision` (working tree) và tests dùng token không có permission cho checker. Đây là quyết định thiết kế chính thức (chỉ dựa vào membership/mandate + maker-checker) hay là regression cần khôi phục kiểm tra claim `approval-request:decide`?
2. **Reporting JWT**: `ReportingSecurityConfiguration` thiếu `JwtDecoder` bean và deploy không có `KEYCLOAK_ISSUER_URI`/`KEYCLOAK_JWK_SET_URI`. Có phải service đang dở dang? Cần cấu hình theo chuẩn nào (audience `reporting-service`)?
3. **Payment internal authorization**: `/internal/payments/**` hiện chỉ `authenticated()`. Có dự kiến thêm authority/scope (`payment:internal-write`) hay giới hạn network/mTLS giữa transfer và payment?
4. **Corporate transfer execution**: `DeferredExecutionAdapter` và `cancel` ném `UnsupportedOperationException`. Có kế hoạch triển khai thực tế (adapter nào, trạng thái nào) và `refreshApproval` có nên tự submit payment khi APPROVED/INTERBANK không?
5. **Transaction boundary**: việc gọi HTTP ledger/corporate/payment trong `@Transactional` của transfer-service có phải chấp nhận tạm thời? Có cần chuyển sang outbox/state machine/Saga và chấp nhận eventual consistency không?
6. **Idempotency**: `PaymentSubmissionClient` không gửi `Idempotency-Key` — có phải thiếu sót? Retail transfer có cần xử lý race `DuplicateKeyException` trả replay thay vì 500 không?
7. **Kafka/EDA scope**: chỉ `TransferFailed` được dùng Kafka đúng không? Các bảng `processed_events` ở audit/reporting và consumer/projection dự kiến có được triển khai không? Có topic/partition/consumer group nào khác ngoài repo (hạ tầng)?
8. **Flyway/migration**: vì sao identity/party/branch/corporate/transfer tắt Flyway? Schema của các service này được tạo bởi init script/compose hay công cụ nào? Có cần bật lại không?
9. **Database isolation**: có kế hoạch tách DB vật lý theo service hay tiếp tục schema-per-service chung? `identity-provisioner` truy cập trực tiếp `identity_schema` có được phép lâu dài không?
10. **Port/deploy**: port mặc định trùng nhau (account/transfer, ledger/payment, notification/reporting) và Dockerfile EXPOSE sai — có cần chuẩn hóa lại không? K8s thiếu frontend/identity-provisioner có chủ đích không?
11. **Security token logging**: dòng `console.log` token ở `auth.ts:69` có phải debug tạm thời cần xóa ngay không?
12. **Ledger ownership**: ledger-service có cần kiểm tra account ownership/eligibility thay vì tin internal caller không? Có cơ chế service-to-service auth mạnh hơn `client_credentials` (mTLS, audience hẹp) dự kiến không?
13. **Retail transfer scope**: hiện chỉ cho phép chuyển giữa 2 account cùng party của người gọi; có dự kiến mở chuyển liên party/liên ngân hàng bán lẻ không?
14. **Reporting export**: có worker sinh file export dự kiến không? Định dạng/file storage/retention thế nào?
15. **Kiểm thử & CI**: có cần bổ sung CI cho frontend (lint/typecheck/test/build), E2E xuyên service, Testcontainers, và smoke test nhiều service không? Hiện CI chỉ verify Maven + build image + smoke api-docs.
16. **`requireManage` scope mismatch** *(updated)*: `AccountAuthorizationService.requireManage` dùng `scopeType="ACCOUNT"` nhưng `identity_schema.authorization_grant` chỉ cho phép `SELF|ORGANIZATION|BRANCH`. Permission `account:manage` cũng là `PENDING_IMPLEMENTATION` trong catalog. Endpoint block/unblock có đang hoạt động không? Có migration thêm `ACCOUNT` vào CHECK constraint chưa?

---

## Phụ lục: Các phần chưa kiểm chứng (Unverified)

- Không chạy ứng dụng/test/migration/Keycloak/Kafka/Postgres trong phiên phân tích (read-only); mọi kết luận runtime (khởi động thất bại do thiếu `JwtDecoder`, hành vi Keycloak realm, Kafka retry/DLT thực tế, Flyway schema state) chỉ suy luận từ mã nguồn/cấu hình.
- Không đọc toàn bộ nội dung file `.env`/secret; chỉ kiểm tra tên biến/cấu trúc.
- Không kiểm tra dữ liệu thực tế trong DB, topic Kafka, hay trạng thái cluster Kubernetes.
- Không chạy frontend build/typecheck/lint; chỉ đọc cấu hình và test files.
- Chi tiết một số repository/migration (ví dụ toàn bộ schema corporate/party/branch) có thể chưa được liệt kê đầy đủ từng cột; báo cáo tập trung vào bảng/khóa/logic chính đã đọc.
- Các thay đổi chưa commit khác trong `.github/modernize/**` và `graphify-out/**` không thuộc phạm vi source code ứng dụng, không được phân tích như sản phẩm.
