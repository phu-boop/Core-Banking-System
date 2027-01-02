# Kế hoạch Triển khai — Tháng 1/2027 (Core Banking System)

**Cập nhật:** 2027-01-02
**Status:** PARTIALLY IMPLEMENTED — source/test items are recorded as completed in this dated plan; live cross-portal E2E remains blocked on configuration and running services.
**Nhánh làm việc:** `modernize/java-20261222124829`

> Ghi chú trạng thái nhanh:
> - Đã commit: `96884b2` (Corporate Approval BFF/UI), `a31e39e` (Interbank Transfer hardening #1–#5).
> - Đang chờ bạn tự commit: phân quyền `payment-service` mục `#6` (`payment:submit`, `payment:read`, `payment:reconcile`, `payment:outcome:record`).

---

## Baseline đã hoàn thành

- [x] **Self-registration & OTP lifecycle** (`identity-provisioner`, `notification-service`, `internet-banking`)
- [x] **Retail account list & balance** (`account-service`, `ledger-service`, `internet-banking`)
- [x] **Retail internal transfer & `TransferFailed` in-app notification + unread badge** (`transfer-service`, `notification-service`, `internet-banking`)
- [x] **User Provisioning Maker–Checker** (`identity-provisioner`, `teller-portal`, `admin-portal`)
- [x] **Account Opening Maker–Checker** Phase 1–4 (`account-service`, `teller-portal`, `admin-portal`)
- [x] **Branch-scoped Customer Lookup** (`party-service`, `teller-portal`, `admin-portal`)
- [x] **Account Lifecycle Block / Unblock / Close Maker–Checker** (`account-service`, `teller-portal`, `admin-portal`)
- [x] **Corporate Approval BFF & UI** (`corporate-service`, `admin-portal` `/corporate/approvals`)
- [x] **Interbank Transfer backend hardening (#1–#5)** (`transfer-service` + `payment-service`: `Idempotency-Key`, mock provider guard, deferred submit, timeout → `UNRESOLVED_INTERBANK`, `FOR UPDATE` + conditional terminal status update)
- [~] **Payment Service least-privilege auth (#6)** *(code & test pass 27/27, chờ commit)*

---

## Danh sách công việc tiếp theo (làm từng bước)

### 1. Admin Portal — Tra cứu Audit (`/audit`) *(khuyến nghị #1)*
- **Trạng thái:** `[x] Đã hoàn thành (chờ commit)`
- **Sẵn sàng:** Backend `GET /v1/audit/records` (`actorId`, `resourceType`, `resourceId`, `organizationId`, `branchId`, `limit`) tại [`services/audit-service/.../AuditController.java`](../../../services/audit-service/src/main/java/com/banking/platform/audit/web/AuditController.java).
- **Ghi chú:** Giữ nguyên `capabilities.mjs` (để không phá test hiện có); route tĩnh `/audit` ghi đè `[feature]/page.tsx`. Khi chạy live, nhớ gán role `audit:read` trên Keycloak UI.
- **Checklist:**
  - [x] Rà soát `AuditAuthorizationService` — hỗ trợ Keycloak `resource_access[audience].roles` (`audit:read`/`audit:write`) song song legacy claims; bỏ qua filter rỗng
  - [x] Ghi nhận audit-of-audit structured log (`AUDIT_SEARCH`) cho mỗi lượt tra cứu; schema chỉ chứa metadata (không PII/secret)
  - [x] Đồng bộ audience `audit-service` & bearer-only client roles (`audit:read`, `audit:write`) trong `deploy/local/keycloak/realm-core-banking.json`
  - [x] Thêm shared contract `@corebank/api-contracts/audit` + test
  - [x] Thêm BFF `GET /api/audit/records` + trang `/audit` trên `admin-portal` (đã có sẵn trong `navigation.mjs`)
  - [x] Đồng bộ `AUDIT_SERVICE_BASE_URL` trong `.env.example`, `.env` local và `deploy/kubernetes/local/frontend-config.yaml`
  - [x] Chạy `audit-service` `mvn verify`, `frontend` tests, lint/typecheck, `graphify update .`

---

### 2. Admin Portal — Quản lý Chi nhánh (`/branches`) *(nhanh nhất)*
- **Trạng thái:** `[x] Đã hoàn thành (chờ commit)`
- **Sẵn sàng:** Backend `GET /v1/branches`, `GET /v1/branches/{branchId}`, `POST /v1/branches` tại [`services/branch-service/.../BranchController.java`](../../../services/branch-service/src/main/java/com/banking/platform/branch/web/BranchController.java).
- **Ghi chú:** Giữ nguyên `capabilities.mjs`; route tĩnh `/branches` ghi đè `[feature]/page.tsx`. Khi chạy live, nhớ thêm audience `branch-service` cho `core-banking-admin` và gán role `branch-catalog-admin` chỉ cho admin được phép tạo chi nhánh.
- **Checklist:**
  - [x] Đồng bộ audience `branch-service` và client role `branch-catalog-admin` (không gán mặc định) trong `realm-core-banking.json`
  - [x] Cập nhật `frontend/test/keycloak-client.test.mjs`
  - [x] Thêm shared contract `@corebank/api-contracts/branch` + test
  - [x] Thêm BFF `/api/branches` (`GET`/`POST`, same-origin) + `/api/branches/[branchId]` (`GET`) trên `admin-portal`
  - [x] Đồng bộ `BRANCH_SERVICE_BASE_URL` trong `.env.example`, `.env` local và `deploy/kubernetes/local/frontend-config.yaml`
  - [x] Thêm trang `/branches` (danh sách, lọc trạng thái, phân trang, xem chi tiết, tạo mới có kiểm soát)
  - [x] Chạy `branch-service` `mvn verify`, `frontend` tests, lint/typecheck, `graphify update .`

---

### 3. Admin Portal — Báo cáo & Export (`/reports`)
- **Trạng thái:** `[x] Đã hoàn thành (chờ commit)`
- **Sẵn sàng:** Backend `GET /v1/reports/{reportType}` và `POST /v1/reports/{reportType}/exports` tại [`services/reporting-service/.../ReportingController.java`](../../../services/reporting-service/src/main/java/com/banking/platform/reporting/web/ReportingController.java) (tham chiếu [`phase-7-channels-operations/feature-spec.md`](../../specifications/features/channels-operations.md)).
- **Ghi chú:** Khi chạy live, thêm audience `reporting-service` cho `core-banking-admin` và gán các client role `report:<type>:read` phù hợp (+ scope claims `organizations`/`accounts`/`branches` khi lọc theo scope).
- **Checklist:**
  - [x] Rà soát `ReportingAuthorizationService` — hỗ trợ Keycloak `resource_access[audience].roles` (`report:*:read`) song song `report_permissions`; normalize filter rỗng trên `ReportingController`
  - [x] Giữ rõ `generatedAt` và `sourceWatermark` (projection read model, không thay thế Ledger)
  - [x] Đồng bộ audience `reporting-service` và bearer-only client roles trong `realm-core-banking.json`
  - [x] Thêm shared contract `@corebank/api-contracts/reporting` + test
  - [x] Thêm BFF `GET /api/reports/[reportType]` & `POST /api/reports/[reportType]/exports` (same-origin, chống trùng bằng `exportKey`)
  - [x] Đồng bộ `REPORTING_SERVICE_BASE_URL` trong `.env.example`, `.env` local và `deploy/kubernetes/local/frontend-config.yaml`
  - [x] Thêm trang `/reports` trên `admin-portal` + cập nhật `navigation.mjs`
  - [x] Chạy `reporting-service` `mvn verify`, `frontend` tests, lint/typecheck, `graphify update .`

---

### 4. Internet Banking / Admin — Chuyển khoản Doanh nghiệp & Liên ngân hàng (UI/BFF)
- **Trạng thái:** `[x] Đã hoàn thành (chờ commit)`
- **Sẵn sàng:** Backend `transfer-service` + `payment-service` đã hardening xong mục `#1–#6` (tham chiếu [`interbank-transfer/feature-spec.md`](../../specifications/transfer/interbank-transfer.md) và [`corporate-approval/feature-spec.md`](../../specifications/features/corporate-approval.md)).
- **Ghi chú:** Giữ nguyên contract retail transfer (vẫn từ chối `INTERBANK_SETTLED` cho retail). Tạo contract riêng `@corebank/api-contracts/corporate-transfer` để không phá test retail hiện có.
- **Checklist:**
  - [x] Chốt scope UI: `internet-banking` `/corporate` (maker submit + lookup + refresh approval + refresh payment; interbank chỉ VND)
  - [x] Giữ nguyên phân quyền Keycloak (`transfer-service`, `payment-service` — tách biệt `payment:outcome:record`)
  - [x] Thêm shared contract `@corebank/api-contracts/corporate-transfer` hỗ trợ `PENDING_INTERBANK`, `UNRESOLVED_INTERBANK`, `INTERBANK_SETTLED`, `INTERBANK_FAILED`
  - [x] Xây BFF `/api/transfers/corporate/**` (same-origin, bắt buộc `Idempotency-Key`) + UI cảnh báo `UNRESOLVED_INTERBANK` không báo failed giả
  - [x] Cập nhật tests, lint/typecheck, `graphify update .`

---

### 5. Teller Portal — Tiền mặt tại quầy (`cash/deposit`, `cash/withdrawal`, `receipts`, `history`)
- **Trạng thái:** `[x] Đã hoàn thành (chờ commit)`
- **Tài liệu:** [`docs/specifications/teller/cash.md`](../../specifications/teller/cash.md)
- **Ghi chú:** Khi chạy live, nhớ migrate `identity_schema` lên **V25**, cấu hình 2 service client Keycloak (`cash-service-ledger-writer`, `cash-service-eligibility-reader`), thêm audience `cash-service` trên 2 portal client và mở 1 row `cash_schema.cash_drawers` (`status='OPEN'`) cho chi nhánh `HCM-001`.
- **Checklist:**
  - [x] Viết spec chi tiết `docs/specifications/teller/cash.md`
  - [x] Duyệt 5 quyết định mở trong §8 (`cash-service :8094`, rút ≥ 50tr VND, GL theo chi nhánh, balance Ledger + `enforceSufficientFunds`, receipt JSON/HTML in trình duyệt)
  - [x] Implement `identity V25`, `account-service` `/staff-eligibility`, `services/cash-service` (`:8094`) + Flyway `cash_schema V1` + unit/IT tests
  - [x] Implement `@corebank/api-contracts/teller-cash`, BFF & UI trên `teller-portal` (`/cash/deposit`, `/cash/withdrawal`, `/receipts`, `/history`) và `admin-portal` (`/cash/approvals`)
  - [x] Chạy `mvn verify` (`cash-service`, `account-service`, `identity-provisioner`), `frontend` tests, lint/typecheck, `graphify update .`

---

### 6. Kiểm thử E2E Live trên Stack thật *(đã rà soát hạ tầng — sẵn sàng chạy sau khi sync Keycloak & `.env`)*
- **Trạng thái:** `[~] Đã kiểm tra Docker/DB & hoàn tất realm JSON (chờ bạn sync Keycloak UI, tạo `cash-service/.env` và khởi động services)`
- **Hiện trạng đo được (2027-01-01):**
  - Docker infra **healthy:** `postgres:5432`, `keycloak:8180`, `kafka:9092/9094`, `kafka-ui:8089`, `mailpit:1025/8025`.
  - Chưa có backend Spring Boot (`8080–8094`) hay frontend Next.js (`3000–3002`) nào đang chạy.
  - DB `core_banking` Flyway hiện tại: `identity_schema` **V24** (`BANK_TELLER` & `BRANCH_MANAGER` v4), `account_schema` **V3**, `party_schema` **V1**, `branch_schema` **V1**, `ledger_schema` **V2**, `audit_schema` **V2**, `reporting_schema` **V2** (chưa có `cash_schema`).
  - `services/cash-service/.env` chưa tạo (cần copy từ `services/cash-service/.env.example`).
- **Đồng bộ Keycloak UI (`http://localhost:8180`) trước khi chạy:**
  - `core-banking-teller`: thêm audience `party-service`, `cash-service`.
  - `core-banking-admin`: thêm audience `party-service`, `corporate-service`, `payment-service`, `audit-service`, `branch-service`, `reporting-service`, `cash-service`.
  - `core-banking-web`: thêm audience `payment-service`.
  - Khai báo bearer-only clients & roles (chỉ gán cho account/service-account được phép):
    - `payment-service` (`payment:submit`, `payment:read`, `payment:reconcile`, `payment:outcome:record`)
    - `audit-service` (`audit:read`, `audit:write`)
    - `branch-service` (`branch-catalog-admin` bổ sung cạnh `branch-reference-reader`)
    - `reporting-service` (`report:account:read`, `report:transaction:read`, `report:audit:read`, `report:operational:read`)
    - `account-service` (`account-eligibility-reader`) & `ledger-service` (`ledger-journal-writer`, `ledger-journal-reader`)
  - Tạo 2 service account clients (đã khai báo sẵn trong `realm-core-banking.json`): `cash-service-ledger-writer` và `cash-service-eligibility-reader`.
- **Checklist luồng E2E:**
  - [ ] Start backend services để Flyway tự migrate (`identity V25`, `account V4`, `party V2`, `cash V1`), nâng cấp 2 row `role_assignment` test lên v5, và insert 1 row `cash_schema.cash_drawers` (`status='OPEN'`) cho `HCM-001`
  - [ ] `account-opening` (Teller lập yêu cầu → Admin duyệt → Account mở)
  - [ ] `customer-lookup` (tìm kiếm khách hàng theo branch scope, autocomplete ở form)
  - [ ] `account-lifecycle` (Block / Unblock / Close Maker–Checker)
  - [ ] `corporate-approval` (Admin `/corporate/approvals`: policy, activate, decision, history)
  - [ ] `interbank-transfer` + `payment-service` (timeout → `UNRESOLVED_INTERBANK`, phân quyền `403`, terminal status không bị ghi đè)
  - [ ] `audit` (Admin `/audit`), `branches` (Admin `/branches`), `reports` (Admin `/reports`)
  - [ ] `teller-cash` (Teller `/cash/deposit`, `/cash/withdrawal`, `/receipts`, `/history` & Admin `/cash/approvals` rút ≥ `50.000.000 VND`)

---

## Quy ước làm việc khi triển khai từng mục

- Chạy `graphify query` trước khi tìm/đọc source code mới; chạy `graphify update .` sau khi sửa code.
- Chạy `mvn verify` **tuần tự từng service** (tránh xung đột Testcontainers Ryuk).
- Không commit file `.env`, không log raw access/refresh/ID tokens hoặc PII.
- Không nhận `branchId` trực tiếp từ browser trong BFF — luôn derive từ session/staff scope ở server.
- Không sửa `capabilities.mjs` nếu chưa cập nhật đồng bộ với tests đang assert trạng thái cũ.

## Rà soát frontend tiếp theo (2027-01-02)

- Ghi nhận kết quả rà soát và backlog theo thứ tự tại [`frontend-gap-plan-2027-01.md`](./frontend-gap-plan-2027-01.md).
- Không có capability Teller/Admin nào trong danh mục hiện tại còn được đánh dấu blocked; Live E2E và một số Phase 8 evidence vẫn bị chặn bởi cấu hình/runtime và các quyết định vận hành.
- Khoảng trống đầu tiên được chọn: người tạo chưa thể hủy user-provisioning request đang `PENDING_APPROVAL`, dù contract/UI đã nhận diện `CANCELLED` là trạng thái cuối.
- [x] Hoàn thiện hủy request maker-only qua Teller BFF; backend yêu cầu grant + đúng người tạo + trạng thái pending, khóa hàng, audit và idempotent retry.
- [x] Hoàn thiện hủy Account Opening maker-only: `POST /v1/account-opening-requests/{requestId}/cancel`, migration V5, Teller BFF và nút hủy inline; maker-only, trạng thái pending, locking, audit và idempotency (AccountOpeningEndpointIntegrationTests: 10/10 pass).
- [x] Đồng bộ user-provisioning/account-opening docs: API và authorization đã triển khai được phân biệt với schema sketch/baseline lịch sử; ghi nhận Teller `/accounts/open`, Admin `/accounts/approvals`, customer lookup `/customers`, cùng các phụ thuộc live chưa xác minh.
- [x] Làm rõ account-opening spec: phân biệt baseline 2026-12-23 với trạng thái hiện tại; cập nhật scope UI, trạng thái `CANCELLED`, idempotency/error model, test evidence, runbook và các quyết định còn mở.
- [x] Đối chiếu Phase 7: trạng thái IMPLEMENTED cùng các mục deferred cho production vẫn đúng; không tìm thấy nhãn blocked/partial lỗi thời cần sửa.
- [x] Bổ sung tests hành vi cho Teller user-provisioning: mapping payload khách mới/liên kết Party có xác thực contract, idempotency key theo fingerprint và lỗi body server/BFF; test/typecheck/lint đều pass.
- [x] Sửa 4 test apply 500 trong `UserProvisioningEndpointIntegrationTests`: migration V28 bổ sung `UPDATE` cho `user_provisioning_idempotency_record`; rerun toàn bộ 24/24 test pass.
- [x] Cập nhật regression legacy provisioning: assertion Flyway version bây giờ mong đợi V28 thay vì V25; `ProvisioningEndpointIntegrationTests` rerun 12/12 pass.
- [x] Cố định idempotency key khi resend OTP trên Internet Banking: UI giữ cùng key cho retry, BFF validate requestId/key, không sinh key mới mỗi lần gọi route; tests/typecheck/lint pass.
- [x] Hardening OTP verify: backend kiểm tra payload hash với Idempotency-Key, reject key trùng nhưng OTP khác bằng `409 IDEMPOTENCY_CONFLICT`; BFF verify validate requestId/key/body OTP 6 số; integration/frontend pass.
- [x] Thêm validator OTP 6 chữ số dùng chung cho BFF và test Node; Internet Banking rerun 35/35 pass.
- [x] Khóa các trường của form Teller trong lúc submit để tránh mất nội dung nhập thêm khi request hoàn tất; thêm `aria-busy`.

---

## Backlog tiếp theo (sau commit `88d6236`)

### Nhóm A — Hoàn thiện các trang `BlockedFeature`
- [x] **#1 Teller `/customers` (Tra cứu khách hàng)** — dùng BFF `/api/customers/lookup` & `party-service` `GET /v1/customers` có sẵn, hiển thị bảng kết quả, lọc loại/trạng thái/từ khóa, sao chép Party UUID, tóm tắt hồ sơ & lối tắt sang Mở TK / Liên kết user / Vòng đời TK *(chờ commit)*
- [x] **#2 Internet Banking `/transactions` (Lịch sử giao dịch khách hàng)** — thêm `GET /v1/transfers/internal` phân trang + lọc theo `accountId`/`status`/`from`/`to` (strictly actor-scoped) trên `transfer-service`, contract `@corebank/api-contracts/retail-history`, BFF `GET /api/transfers/internal`, và UI `/transactions` *(chờ commit)*
- [x] **#3 Teller `/accounts` & #6 Admin `/accounts` (Tra cứu tài khoản nhân viên)** — thêm `GET /v1/staff/accounts` (branch-scoped, masked `****XXXX`, tái dùng grant `account-opening`/`account-lifecycle`) trên `account-service`, contract `@corebank/api-contracts/staff-account`, BFF `GET /api/staff/accounts`, và UI `/accounts` cho cả 2 portal *(chờ commit)*
- [x] **#4 Admin `/users` (Danh bạ người dùng)** — thêm `GET /v1/identity/admin/users` (`identity-admin-directory-reader`) trên `identity-service`, contract `@corebank/api-contracts/identity-directory`, BFF `GET /api/users`, và UI `admin-portal` `/users` *(chờ commit)*
- [x] **#5 Admin `/roles` (Quản lý roles & permissions maker-checker)** — bổ sung `GET /internal/v1/provisioning/{role-versions,assignments,requests}` trên `identity-provisioner`, contract `@corebank/api-contracts/role-management`, BFF `/api/roles/**`, và UI `admin-portal` `/roles` (dry-run, submit, approve, apply với kiểm soát `payloadHash` & SoD) *(chờ commit)*
- [x] **#7 Admin `/operations` (Giám sát vận hành)** — thêm BFF server-side `GET /api/operations/health` probe toàn bộ 13 microservices (không lộ URL nội bộ/actuator chi tiết) và UI `admin-portal` `/operations` *(hoàn thành toàn bộ `BlockedFeature` Nhóm A; outbox replay thuộc Phase 8)*

### Nhóm B — Backend đã có endpoint, chưa có UI/BFF
- [x] **#8 Corporate Org, Members & Mandates** — thêm contract `@corebank/api-contracts/corporate-org`, BFF `/api/corporate/organizations/**`, và UI `admin-portal` `/corporate/organizations` (tạo/tra cứu tổ chức, thêm/xem members, cấp/xem mandates) *(chờ commit)*
- [x] **#9 Transfer Execute/Cancel & Payment Reconcile/Outcome** — thêm BFF + nút `Thực thi`/`Hủy` trên `internet-banking` `/corporate`; thêm contract `@corebank/api-contracts/payment-ops`, BFF `/api/payments/[paymentId]/**`, và UI `admin-portal` `/payments` (lookup, reconcile, record verified outcome với `payment:outcome:record`) *(chờ commit)*
- [x] **#10 Cash Drawer Management** — thêm `GET /v1/cash/drawer`, `POST /v1/cash/drawer/{open,close}` + tổng kết thu/chi ngày trên `cash-service`; BFF & UI `teller-portal` `/cash/drawer` *(chờ commit)*
- [x] **#11 Cập nhật hồ sơ khách hàng KYC** — thêm BFF `GET/PATCH /api/customers/[partyId]` và form cập nhật inline (optimistic locking `version`) ngay trong `teller-portal` `/customers` *(chờ commit)*
- [x] **#12 Notification Delivery & Retry Ops** — thêm BFF `/api/notifications/[notificationId]/**` và UI `admin-portal` `/notifications` (tra cứu, attempts, deliver) *(chờ commit)*
- [x] **#13 Hồ sơ cá nhân (`internet-banking`)** — thêm BFF `GET /api/profile` (`GET /v1/identity/me`) và trang `/profile` *(chờ commit)*

### Nhóm C — Production Readiness (Phase 8)
- [~] Xem [`docs/specifications/features/production-readiness.md`](../../specifications/features/production-readiness.md) — đã triển khai outbox backlog/replay và release Go/No-Go evidence gate; còn SLO targets, RPO/RTO, provider/secret-store topology chờ xác nhận.

### Đợt bổ sung Mức 1 (2027-01-02)
- [x] **Corporate Transfer List (`GET /v1/transfers?organizationId=...`)** — thêm API list theo tổ chức trên `transfer-service`, `GET /api/transfers/corporate` và bảng danh sách trên `internet-banking` `/corporate` *(chờ commit)*
- [x] **Tạo Party độc lập (`POST /v1/customers`)** — thêm `POST /api/customers` và form **Tạo Party mới** (`ORGANIZATION` / `INDIVIDUAL`) trên `teller-portal` `/customers` *(chờ commit)*
- [x] **Chi tiết tài khoản (`internet-banking` `/accounts/[accountId]`)** — số dư posted, link từ `/accounts`, 10 giao dịch nội bộ gần nhất lọc theo `accountId` *(chờ commit)*

### Đợt bổ sung Mức 2 (2027-01-02)
- [x] **Ledger Journal Lookup & Reversal (`admin-portal` `/ledger`)** — BFF `/api/ledger/{journals,operations}/**` và UI tra cứu bút toán + tạo bút toán đảo (`ledger-journal-reader`/`ledger-journal-reverser`) *(chờ commit)*
- [x] **Cash Audit Trail View (`cash-service` + `teller-portal` `/history`)** — thêm `GET /v1/cash/transactions/{id}/audit`, BFF & bảng timeline audit inline trên `/history` *(chờ commit)*
- [x] **Branch Lifecycle Update (`branch-service` + `admin-portal` `/branches`)** — thêm migration `V2__grant_branch_update.sql`, `PATCH /v1/branches/{branchId}`, BFF & form cập nhật tên/trạng thái chi nhánh *(chờ commit)*
- [x] **Danh bạ người thụ hưởng (`transfer-service` `V7` + `internet-banking` `/beneficiaries`)** — lưu/xem/xóa thụ hưởng `INTERNAL`/`INTERBANK` scoped theo `owner_subject`, sao chép nhanh khi chuyển tiền *(chờ commit)*
- [x] **Quick-pick người thụ hưởng trên form chuyển tiền (`internet-banking`)** — dropdown chọn nhanh trên `/transfers/internal` (khớp tài khoản đủ điều kiện) và `/corporate` (tự điền `operationType`/`currency`/`operationReference`) *(chờ commit)*
- [x] **Hộp thư thông báo nội bộ cho nhân viên (`teller-portal` & `admin-portal` `/inbox`)** — tái dùng `NotificationInboxController` (`/v1/notifications`, `/{id}/read`), BFF `/api/notifications/inbox/**`, bổ sung `NOTIFICATION_API_BASE_URL` cho `teller-portal` *(chờ commit)*
- [x] **Đồng bộ `capabilities.mjs` & badge trang chủ (`teller-portal` & `admin-portal`)** — cập nhật trạng thái thực tế (`IMPLEMENTED`; riêng `admin/operations` là `PARTIALLY IMPLEMENTED` chờ outbox Phase 8) và cập nhật `capabilities.test.mjs` *(chờ commit)*
- [x] **Limits & Fee Engine (MVP VND)** — migration `V8__create_limits_and_fees.sql`, `TransferPolicyService` (kiểm tra hạn mức/lần & ngày `Asia/Ho_Chi_Minh`, tính phí `FIXED`/`PERCENT` min/max), `GET/PUT /v1/transfer-policies`, `GET /v1/transfer-policies/quote`, UI `admin-portal` `/limits` và báo giá phí inline trên `internet-banking` *(đã commit `b204d27`)*
- [x] **Dọn nhãn `(PROPOSED)` cũ** trong `account-opening/feature-spec.md` & `user-provisioning/feature-spec.md` → `(IMPLEMENTED)` *(đã commit `b204d27`)*

---

## Roadmap còn lại (sau commit `b204d27`)

### Wave 1 — Quick Wins (Backend đã có endpoint, chỉ nối BFF + UI)
- [x] **#1 Tự mở tài khoản (`internet-banking` `/accounts/open`)** — `POST /v1/accounts` (derive `partyId` từ `/v1/identity/me` ở server) *(chờ commit)*
- [x] **#2 Tổ chức DN của tôi (`internet-banking` `/corporate/organization`)** — `GET /v1/organizations/current`, `/members/me`, `/members/me/mandates` + quick-pick org trên `/corporate` *(chờ commit)*
- [x] **#3 Tra cứu số dư Ledger (`admin-portal` `/ledger`)** — `GET /internal/ledger/accounts/{accountId}/balance` *(chờ commit)*
- [x] **#4 API Docs Hub (`admin-portal` `/api-docs`)** — `GET /specs/{serviceName}` qua `api-docs-service:8090` *(chờ commit)*
- [x] **#5 Khóa/mở khóa TK khẩn cấp (`admin-portal` `/accounts`)** — `POST /v1/accounts/{accountId}/{block,unblock}` (`account:manage`) *(chờ commit)*
- [x] **#6 Chi tiết & đối soát tiền mặt (`teller-portal` & `admin-portal`)** — `GET /v1/cash/transactions/{id}` và `POST .../reconcile` *(chờ commit)*

### Wave 2 — Mở rộng nghiệp vụ
- [x] **#7 Chuyển tiền nội bộ P2P (khác khách hàng)** — giữ nguyên invariant same-party ở `/v1/transfers/internal`; thêm `GET /internal/v1/accounts/{id}/recipient-summary` (`account-service`), `GET /v1/transfers/p2p/recipients/{id}` & `POST /v1/transfers/p2p` (`transfer-service`), BFF & trang `internet-banking` `/transfers/p2p` *(chờ commit)*
- [x] **#8 Xuất sao kê CSV & biên lai in được (`internet-banking`)** — xuất CSV có chống formula-injection trên `/transactions`, bản in biên lai `@media print` trên `/transfers/[transferId]` *(chờ commit)*
- [x] **#9 Lịch sử & tải file export báo cáo (`reporting-service` + `admin-portal`)** — thêm `GET /v1/reports/{reportType}/exports`, bảng lịch sử job và tải ngay CSV/JSON từ projection *(chờ commit)*
- [x] **#10 Cảnh báo trùng lặp khách hàng soft-match (`party-service` + `teller-portal`)** — thêm `GET /v1/customers/duplicates` (branch-scoped, human review) và nút kiểm tra trùng trước khi tạo Party *(chờ commit)*
- [x] **#11 Hạch toán GL thu phí chuyển tiền thực tế (`transfer-service` → `ledger-service`)** — thêm `postInternalJournalWithFee` (3-leg balanced double-entry nguyên tử) kích hoạt khi cấu hình `transfer.fee.gl-revenue-account-id` (`TRANSFER_FEE_GL_REVENUE_ACCOUNT_ID`), mặc định tắt khi chưa cấp GL fee account *(chờ commit)*
- [x] **#12 Tạo/gửi thử thông báo thủ công (`admin-portal` `/notifications` `POST /internal/notifications`)** — thêm BFF `POST /api/notifications` và form tạo thông báo thủ công *(chờ commit)*

### Wave 3 — Chất lượng & Live E2E
- [x] **#13 Integration tests (Testcontainers)** — đã chạy tuần tự `mvn verify` PASS cả 5 service: `transfer-service`, `account-service`, `branch-service`, `reporting-service`, `party-service` (xác minh toàn bộ migration `V2`, `V7`, `V8`) *(đã commit `7db0da4`)*
- [ ] **#14 Live E2E smoke test xuyên 3 portal** (điền 3 secret `cash-service/.env`, đồng bộ Keycloak `:8180`, cấp `transfer-policy:manage`)

---

## Đợt cải tiến tiếp theo (sau commit `7db0da4`)

### Nhóm A — Vá trải nghiệm thật cho các luồng đã có
- [x] **#1 Hiển thị giao dịch P2P *nhận tiền* (Incoming)** — mở rộng query lịch sử theo `accountId` sở hữu (check ownership qua `account-service`) và hiển thị chiều Tiền vào (+)/Tiền ra (-) *(chờ commit)*
- [x] **#2 Duyệt lệnh DN trên `internet-banking` (`/corporate/approvals`)** — nối `approval-requests` (`GET`, `/decisions`) cho checker DN *(chờ commit)*
- [x] **#3 Sửa người thụ hưởng (`PATCH /v1/beneficiaries/{id}`)** — backend + BFF + sửa inline trên `/beneficiaries` *(chờ commit)*
- [x] **#4 Audit before/after khi sửa Hạn mức & Phí** — migration `V9__create_transfer_policy_audit.sql` + `GET /v1/transfer-policies/audit` + bảng lịch sử trên `admin-portal /limits` *(chờ commit)*
- [x] **#5 Liên kết bảo mật tài khoản trên `/profile`** — nút đổi mật khẩu / quản lý phiên sang Keycloak Account Console *(chờ commit)*

### Nhóm B — Tính năng ngân hàng số mới (MVP-compatible, VND)
- [x] **#6 Dashboard KPI thực tế (`admin-portal` `/` & `teller-portal` `/`)** — đếm real-time yêu cầu chờ duyệt và trạng thái quỹ tiền mặt *(chờ commit)*
- [x] **#7 Thông báo P2P nhận tiền & chuyển thành công (In-app)** — `P2PReceived` event qua outbox, listener notification-service, inbox template `P2P_RECEIVED`, đồng thời giữ `TRANSFER_SETTLED` cho người gửi *(đã triển khai 2027-01-02)*
- [x] **#8 Chuyển tiền định kỳ / hẹn giờ (Scheduled / Standing Orders)** — migration `V10__create_scheduled_transfers.sql`, `ScheduledTransferController`, BFF & UI `internet-banking /transfers/scheduled` *(chờ commit)*
- [x] **#9 Mã QR nhận tiền nội bộ (Internal QR)** — mã payload `CBS-PAY|accountId|amount|VND` & deep-link P2P trên `/accounts/[accountId]` + nút nạp mã nhanh trên `/transfers/p2p` *(chờ commit)*

### Nhóm C — Test chuyên biệt & Live E2E
- [x] **#10 Integration tests chuyên biệt** — đã bổ sung & chạy PASS trên Testcontainers: `Beneficiaries` (`POST/PATCH/DELETE`), `TransferPolicy` (`403`/`200`) + `audit` (`V8`/`V9`), `ScheduledTransfers` (`V10`), `GET /v1/customers/duplicates`, và `listExports` *(chờ commit)*
- [ ] **#11 Live E2E smoke test xuyên 3 portal**

---

## Kế hoạch đề xuất (4 đợt)

### Đợt 1 — Quick Wins Parity (Frontend + CRUD nhỏ, nhanh & rủi ro thấp)

1. [x] **#1** BFF + nút xem lịch sử duyệt DN trên `internet-banking` `/corporate/approvals`.
2. [x] **#2** BFF + hiển thị trạng thái thật trên `internet-banking` `/register/complete` (`self-registration/{id}/status`).
3. [x] **#3** Thêm `PATCH /v1/scheduled-transfers/{id}` và `DELETE /v1/scheduled-transfers/{id}` trên `transfer-service`; bổ sung UI sửa/xóa trên `internet-banking` `/transfers/scheduled`.
4. [x] **#11** Dọn nhãn lỗi thời trong `plan-jan.md`, `phase-7-channels-operations/feature-spec.md` và `account-opening/feature-spec.md`.

### Đợt 2 — Nghiệp vụ Cross-Service cốt lõi

1. [x] **#5** Hỗ trợ `P2P_RECEIVED` cho người nhận:
   - Thêm API server-to-server least-privilege `partyId → userId` trong `identity-service`.
   - Chỉ `transfer-service` được phép gọi API nội bộ này.
   - Không expose `partyId` hoặc `userId` ra browser.
2. [x] **#7** Thêm guard kiểm tra số dư bằng 0 từ Ledger khi duyệt `CLOSE` ở `account-service`.
   - Ưu tiên config flag hoặc trả `422 ACCOUNT.NON_ZERO_BALANCE`.
   - **Recheck 2027-01-03:** `AccountLifecycleEndpointIntegrationTests` mặc định còn 1/3 test fail vì fixture `LedgerBalanceClient` chưa stub số dư nhưng test mong `CLOSE` thành công (nhận 503). Khi tắt guard bằng `account.lifecycle.close-balance-check-enabled=false`, suite pass 3/3; cần cập nhật fixture/test riêng trước khi coi suite mặc định là xanh.
3. [x] **#9** Thêm `GET /internal/notifications` có phân trang và filter; bổ sung bảng danh sách trên `admin-portal` `/notifications`.

### Đợt 3 — Hardening & IAM Lifecycle

1. [x] **#6** Xử lý `user-provisioning` P0-4:
   - Tách HTTP outbound khỏi `@Transactional`.
   - Thêm idempotency/locking chống apply trùng.
   - Thống nhất `X-Correlation-Id` xuyên suốt luồng provisioning.
2. [x] **#8** Thêm API và UI `Disable / Lock / Unlock user` trên `admin-portal` `/users`.
   - Áp dụng maker-checker hoặc phân quyền operator phù hợp.
   - Ghi audit đầy đủ cho mọi thay đổi trạng thái.

### Đợt 4 — Live E2E Verification

1. [~] **#10** Sau khi điền 3 secret trong `cash-service/.env` và đồng bộ Keycloak trên `:8180`, chạy kiểm thử E2E xuyên suốt cả 3 portal.
   - Bao phủ Cash.
   - Bao phủ Limits/GL fee.
   - Bao phủ Scheduled Runner `V11`.
   - Bao phủ `TRANSFER_SETTLED` và `P2P_RECEIVED`.
   - **Preflight 2027-01-02:** Docker infra `postgres`, `keycloak`, `kafka`, `kafka-ui` và `mailpit` đang healthy. Backend Spring Boot (`8080–8094`) và frontend Next.js (`3000–3002`) chưa chạy. `CASH_DATASOURCE_PASSWORD`, `CASH_LEDGER_CLIENT_SECRET` và `CASH_ACCOUNT_CLIENT_SECRET` trong `cash-service/.env` đang trống. Minikube/Kubernetes runtime không truy cập được API `192.168.49.2:8443`.
   - **Recheck 2027-01-02:** Sau xác nhận của người dùng, recheck an toàn vẫn thấy cả ba secret trên là trống và không cổng backend/frontend nào lắng nghe. Đợt 4 tiếp tục blocked cho đến khi cấu hình thật được ghi vào `.env` và services được khởi động.
