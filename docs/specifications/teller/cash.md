# Feature Specification: Teller Cash Operations (Deposit, Withdrawal, Receipts & History)

**Feature Branch:** `phase-teller-cash` (historical)
**Created:** 2027-01-01  
**Status:** IMPLEMENTED — source and focused test evidence are recorded in the 2027-01-02 plan. **Live deployment/E2E:** UNVERIFIED; the plan records missing Cash credentials and stopped services.
**Owner Boundary:** Teller Channel (`teller-portal`), Checker (`admin-portal`), Core Ledger (`ledger-service` — nội bộ)

---

## 1. Bối cảnh & Mục tiêu

**Historical baseline:** Khi đặc tả được viết ngày 2027-01-01, `teller-portal` chưa có API hoặc contract cho các năng lực tiền mặt. Sau đó, Cash Service, Identity V25, staff eligibility, shared contract, BFF và portal screens were implemented; see the current API section below and the [January plan](../../plans/active/plan-jan-2027-01.md). Live deployment and cross-portal E2E remain UNVERIFIED.

The implemented scope covers:

1. **Nộp tiền mặt (`cash/deposit`)**
2. **Rút tiền mặt (`cash/withdrawal`)**
3. **Biên nhận giao dịch (`receipts`)**
4. **Lịch sử giao dịch tại quầy (`history`)**

Tài liệu này chốt kiến trúc, bất biến kế toán, phân quyền, API contract, và lộ trình triển khai từng pha để đảm bảo:
- **Không bao giờ** gọi trực tiếp `/internal/ledger/**` từ browser hoặc BFF frontend.
- **Không bao giờ** ghi trùng giao dịch tiền mặt khi retry hoặc timeout.
- **Không bao giờ** suy diễn timeout từ Ledger là thất bại đã xác nhận.

---

## 2. Kiến trúc & Biên giới Dịch vụ (Bounded Context)

Dựa trên kiến trúc hiện tại của repo:

- **`identity-service` (`:8080`):** nguồn sự thật duy nhất về principal và `BRANCH`-scoped grants. Migration V25 hiện seed các permission Cash/Receipt và published Role Version v5 cho `BANK_TELLER` và `BRANCH_MANAGER`; migration không seed role assignments.
- **`branch-service` (`:8082`):** xác minh chi nhánh giao dịch đang `ACTIVE` qua endpoint reference nội bộ.
- **`account-service` (`:8085`):** nguồn sự thật về trạng thái tài khoản (`ACTIVE`, `BLOCKED`, `CLOSED`). Staff eligibility cho Cash đã được bổ sung; live service-client configuration remains environment-dependent.
- **`ledger-service` (`:8086`):** **duy nhất** sở hữu số dư ghi sổ (`posted balance`) và bút toán kép (`journal`). Các endpoint nội bộ đã có tại [`LedgerController`](../../../services/ledger-service/src/main/java/com/banking/platform/ledger/web/LedgerController.java):
  - `POST /internal/ledger/journals` (`ledger-journal-writer`)
  - `POST /internal/ledger/journals/{journalId}/reversals` (`ledger-journal-reverser`)
  - `GET /internal/ledger/operations/{operationKey}` (`ledger-journal-reader`)
  - `GET /internal/ledger/accounts/{accountId}/balance` (`ledger-balance-reader`)
- **`audit-service` (`:8087`):** lưu bản ghi kiểm toán bất biến cho giao dịch tiền mặt, duyệt vượt hạn mức và in lại biên nhận.
- **`cash-service` (`:8094`):** phương án A đã được chọn và implemented. Migration V1 creates `cash_schema` tables for drawers, transactions, idempotency, receipts, and audit. The historical Transfer-module alternative was not selected.

---

## 3. Phân quyền (Identity V25 — Branch-scoped)

| Permission | Scope | Mục đích | Gán mặc định (đề xuất) |
|---|---|---|---|
| `cash:deposit` | `BRANCH` | Teller lập & thực hiện nộp tiền mặt tại quầy | `BANK_TELLER` |
| `cash:withdrawal` | `BRANCH` | Teller lập & thực hiện rút tiền mặt tại quầy | `BANK_TELLER` |
| `cash:approve` | `BRANCH` | Branch Manager duyệt giao dịch vượt ngưỡng Maker–Checker | `BRANCH_MANAGER` |
| `cash:read` | `BRANCH` | Xem lịch sử & chi tiết giao dịch tiền mặt trong chi nhánh | `BANK_TELLER`, `BRANCH_MANAGER` |
| `receipt:read` | `BRANCH` | Xem biên nhận gắn với giao dịch đã xác nhận (`POSTED`) | `BANK_TELLER`, `BRANCH_MANAGER` |
| `receipt:reprint` | `BRANCH` | In lại biên nhận (bắt buộc ghi audit lý do & actor) | `BANK_TELLER`, `BRANCH_MANAGER` |

Quy tắc bắt buộc:
- **Không** nhận `branchId` từ browser payload trong BFF; luôn derive từ session/staff scope phía server.
- **Maker–Checker:** Khi số tiền ≥ ngưỡng cấu hình (xem §8), `approverUserId != requesterUserId` và cùng `branchId`.
- Backend service gọi `ledger-service` bằng `OAuth2 client_credentials` riêng (không forward user JWT vào Ledger).

---

## 4. Bất biến Kế toán & Xử lý Lỗi

### 4.1 Bút toán kép (VND)
Mỗi chi nhánh / ca giao dịch phải ánh xạ với một tài khoản **Cash Drawer / Vault GL** hợp lệ trong `ledger-service`:
- **Nộp tiền mặt (`DEPOSIT`):**
  - `DEBIT`: Branch Cash Drawer GL (`+amount`)
  - `CREDIT`: Customer Account (`+amount`)
- **Rút tiền mặt (`WITHDRAWAL`):**
  - `DEBIT`: Customer Account (`-amount`)
  - `CREDIT`: Branch Cash Drawer GL (`-amount`)

Tổng `DEBIT` = Tổng `CREDIT`, tiền tệ **`VND`**, số tiền dương `scale <= 4`.

### 4.2 An toàn Kết quả Không xác định (Unknown-Outcome Safety)
Trạng thái máy của `cash_transactions`:

- `PENDING_APPROVAL` → (vượt ngưỡng Maker–Checker) chờ `BRANCH_MANAGER`
- `REJECTED` → bị từ chối trước khi gửi Ledger (không có journal)
- `PROCESSING` → đã gửi `POST /internal/ledger/journals` với `operationKey = "cash:" + transactionId`
- `UNKNOWN` → Ledger timeout / `5xx` / lỗi mạng — **tuyệt đối không đánh dấu `FAILED`**, không sinh biên nhận, không trừ/hoàn ngược tự động
- `POSTED` → Ledger xác nhận ghi sổ thành công (`ledgerJournalId` được lưu bất biến) → sinh đúng **1** `cash_receipts`
- `FAILED` → chỉ khi Ledger từ chối nghiệp vụ rõ ràng (vd. không đủ `available funds`, tài khoản `BLOCKED`/`CLOSED`)

Cơ chế đối soát: `POST /v1/cash/transactions/{transactionId}/reconcile` gọi `GET /internal/ledger/operations/{operationKey}` để chốt `UNKNOWN`/`PROCESSING` → `POSTED` hoặc giữ `UNKNOWN`.

### 4.3 `postedBalance` vs `availableFunds`
- Trước khi cho phép `WITHDRAWAL`, backend phải xác minh **khả dụng thực tế (`availableFunds`)** (bao gồm kiểm tra hold/reservation nếu triển khai) và trạng thái tài khoản (`ACTIVE`, không bị `BLOCKED`/`CLOSED`).
- **Không** dùng `postedBalance` từ cache hoặc UI làm điều kiện duyệt rút tiền.

---

## 5. Mô hình Dữ liệu Tối thiểu (`cash_schema`)

1. **`cash_drawers`:** `drawer_id`, `branch_id`, `teller_user_id`, `gl_account_id`, `status` (`OPEN` / `CLOSED`), `currency` (`VND`), `opened_at`, `closed_at`.
2. **`cash_transactions`:** `transaction_id`, `operation_key` (`UNIQUE`), `branch_id`, `drawer_id`, `account_id`, `masked_account_number`, `type` (`DEPOSIT` / `WITHDRAWAL`), `amount NUMERIC(19,4)`, `currency`, `status`, `maker_user_id`, `checker_user_id`, `ledger_journal_id`, `reference_note`, `correlation_id`, `rejection_reason`, `created_at`, `updated_at`, `posted_at`.
3. **`cash_idempotency`:** `(idempotency_key, actor_subject, branch_id, operation)` `PRIMARY KEY`, `payload_hash`, `transaction_id`, `created_at`.
4. **`cash_receipts`:** `receipt_id`, `receipt_number` (`UNIQUE`), `transaction_id` (`UNIQUE`), `branch_id`, `reprint_count`, `issued_at`, `snapshot_json` (bất biến, chỉ lưu số tài khoản đã mask).
5. **`cash_audit`:** append-only record cho `CREATE`, `APPROVE`, `REJECT`, `POST_REQUESTED`, `POSTED`, `FAILED`, `RECONCILE`, `RECEIPT_REPRINT`.

*(Không có foreign key xuyên schema sang `account_schema`, `branch_schema`, `ledger_schema`, hoặc `identity_schema`.)*

---

## 6. API Contract Implemented

The routes below were checked against `CashController`. Branch-scoped endpoints take `branchId` as a query parameter or request field at the service boundary; the BFF must derive the branch from the authenticated staff session, not accept an untrusted browser-supplied scope.

| Method | Path | Quyền | Mô tả |
|---|---|---|---|
| `POST` | `/v1/cash/deposits` | `cash:deposit` | Nộp tiền mặt; `Idempotency-Key` bắt buộc |
| `POST` | `/v1/cash/withdrawals` | `cash:withdrawal` | Rút tiền mặt; `Idempotency-Key` bắt buộc |
| `POST` | `/v1/cash/transactions/{transactionId}/decisions?branchId=...` | `cash:approve` | Duyệt / từ chối giao dịch |
| `POST` | `/v1/cash/transactions/{transactionId}/reconcile?branchId=...` | `cash:read` | Đối soát trạng thái `UNKNOWN`/`PROCESSING` với Ledger |
| `GET` | `/v1/cash/transactions?branchId=...` | `cash:read` | Danh sách theo loại/trạng thái, phân trang |
| `GET` | `/v1/cash/transactions/{transactionId}?branchId=...` | `cash:read` | Chi tiết giao dịch trong phạm vi chi nhánh |
| `GET` | `/v1/cash/transactions/{transactionId}/audit?branchId=...` | `cash:read` | Audit entries của giao dịch |
| `GET` | `/v1/cash/receipts/{receiptId}?branchId=...` | `receipt:read` | Tra cứu biên nhận |
| `POST` | `/v1/cash/receipts/{receiptId}/reprint?branchId=...` | `receipt:reprint` | Ghi audit và trả bản sao biên nhận |
| `GET` | `/v1/cash/drawer?branchId=...` | `cash:read` | Trạng thái drawer và tổng kết trong ngày |
| `POST` | `/v1/cash/drawer/open?branchId=...` | `cash:approve` | Mở drawer với GL account |
| `POST` | `/v1/cash/drawer/close?branchId=...` | `cash:approve` | Đóng drawer |

Mọi lỗi tuân thủ RFC 9457 `application/problem+json` với prefix mã lỗi `CASH.*` (`CASH.INSUFFICIENT_FUNDS`, `CASH.ACCOUNT_INELIGIBLE`, `CASH.MAKER_CHECKER_VIOLATION`, `CASH.DRAWER_CLOSED`, `CASH.RECEIPT_NOT_AVAILABLE`, `CASH.IDEMPOTENCY_CONFLICT`).

---

## 7. Tiêu chí Nghiệm thu (Success Criteria)

- **SC-001:** 100% retry cùng `Idempotency-Key` + cùng payload không tạo thêm giao dịch hay journal; khác payload trả `409`.
- **SC-002:** 100% timeout từ `ledger-service` giữ trạng thái `UNKNOWN`, không tạo biên nhận, không đánh dấu `FAILED`.
- **SC-003:** 100% giao dịch rút tiền trên tài khoản `BLOCKED`/`CLOSED` hoặc thiếu số dư khả dụng bị từ chối trước khi ghi journal.
- **SC-004:** 100% thao tác vượt ngưỡng Maker–Checker từ chối nếu người duyệt trùng người lập hoặc khác `branchId`.
- **SC-005:** 100% biên nhận chỉ được sinh khi `status == POSTED`; mọi thao tác `reprint` tăng `reprint_count` và ghi `cash_audit` + `audit-service`.
- **SC-006:** BFF trên `teller-portal` / `admin-portal` không bao giờ gọi `/internal/ledger/**`, không nhận `branchId` từ browser, và không trả số tài khoản chưa mask.

---

## 8. Quyết định Đã Chốt (2027-01-01)

1. **Vị trí triển khai:** Microservice mới `cash-service` (port **`8094`**, schema `cash_schema`).
2. **Ngưỡng Maker–Checker (VND):** Chỉ áp dụng cho **rút tiền mặt** khi `amount >= 50.000.000 VND` (`cash.approval.withdrawal-threshold-vnd`).
3. **Mô hình Cash Drawer:** 1 GL Account chung cho mỗi chi nhánh (`cash_drawers` với `status = OPEN`).
4. **Hạn mức & Reservation:** MVP kiểm tra trực tiếp số dư + `enforceSufficientFunds = true` nguyên tử tại `ledger-service` (chưa thêm bảng hold/reservation).
5. **Định dạng biên nhận (`receipts`):** JSON bất biến (`cash_receipts.snapshot_json`) + giao diện HTML in trực tiếp trên trình duyệt (reprint gắn nhãn `COPY`).

---

## 9. Lộ trình Triển khai Gốc (Historical)

Các phase dưới đây là kế hoạch ban đầu, không phải trạng thái hiện tại. Kế hoạch tháng 1 ghi nhận backend, contract, BFF/UI và focused tests là hoàn thành; live E2E vẫn đang chờ cấu hình Cash/Keycloak và services.

- **Phase 1 — Chốt spec & quyết định mở (§8):** original approval baseline.
- **Phase 2 — Backend:** Identity V25, internal eligibility, `cash_schema`, Ledger integration and tests.
- **Phase 3 — Contract, BFF & UI:** teller-cash contract, portal BFFs, Teller screens and Admin approvals.
- **Phase 4 — E2E & Hardening:** live Maker–Checker, retries and Ledger unknown-outcome reconciliation; UNVERIFIED.
