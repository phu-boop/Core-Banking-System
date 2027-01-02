# Feature Specification: Account Lifecycle — Block / Unblock / Close (Maker–Checker)

**Created**: 2026-12-31
**Status:** IMPLEMENTED as recorded in the 2027-01-02 plan; current live behavior is UNVERIFIED.

## 1. Mục tiêu
Cho phép giao dịch viên (`BANK_TELLER` v4) gửi yêu cầu **khóa (`BLOCK`)**, **mở khóa (`UNBLOCK`)**, hoặc **đóng (`CLOSE`)** tài khoản thanh toán VND theo nguyên tắc **Maker–Checker (4 mắt)**; Branch Manager (`BRANCH_MANAGER` v4) phê duyệt/từ chối và hệ thống cập nhật trạng thái tài khoản nguyên tử kèm `account_status_history` + append-only audit.

## 2. Chuyển trạng thái hợp lệ
| Hành động | Trạng thái hiện tại hợp lệ | Trạng thái đích |
|---|---|---|
| `BLOCK` | `ACTIVE` | `BLOCKED` |
| `UNBLOCK` | `BLOCKED` | `ACTIVE` |
| `CLOSE` | `ACTIVE`, `BLOCKED` | `CLOSED` (terminal) |

- Mỗi tài khoản chỉ có tối đa 1 yêu cầu `PENDING_APPROVAL` tại một thời điểm (partial unique index).
- `reason` bắt buộc khi tạo yêu cầu (tối đa 120 ký tự, khớp `account_status_history.reason`).
- Khi `APPROVE`, kiểm tra lại trạng thái tài khoản nguyên tử (`UPDATE ... WHERE status = ?`); nếu không khớp trả `409 ACCOUNT.INVALID_TRANSITION` và rollback.
- Kiểm tra số dư = 0 khi đóng tài khoản (tích hợp Ledger) là bước mở rộng production; được tách khỏi Phase 1 để tránh phụ thuộc cứng trong môi trường dev.

## 3. Phân quyền (Identity V24)
- Permission mới (`ACTIVE`): `account-lifecycle:request`, `account-lifecycle:approve`, `account-lifecycle:read` (scope `BRANCH`).
- Role version mới bất biến (giữ nguyên v1/v2/v3):
  - `BANK_TELLER` **v4** (`20000000-0000-4000-8000-000000000007`)
  - `BRANCH_MANAGER` **v4** (`20000000-0000-4000-8000-000000000008`)

## 4. API (`account-service`)
- `POST /v1/account-lifecycle-requests` (cần `Idempotency-Key`, grant `account-lifecycle:request` `BRANCH`)
- `GET /v1/account-lifecycle-requests?branchId&status&page&size` (grant `account-lifecycle:read` `BRANCH`)
- `GET /v1/account-lifecycle-requests/{requestId}` (grant `account-lifecycle:read` đúng branch; khác branch → `404`)
- `POST /v1/account-lifecycle-requests/{requestId}/decisions` (cần `Idempotency-Key`, grant `account-lifecycle:approve` `BRANCH`, maker ≠ checker)

Mọi response luôn che số tài khoản (`****XXXX`). Toàn bộ HTTP outbound (Identity, Branch) chạy ngoài write transaction.

## 5. Frontend
- Shared package `@corebank/api-contracts/account-lifecycle`.
- Teller Portal: `/accounts/lifecycle` + BFF `/api/account-lifecycle/requests/**`.
- Admin Portal: `/accounts/lifecycle-approvals` + BFF `/api/account-lifecycle/requests/**`.
