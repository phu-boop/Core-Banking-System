# Feature Specification: Branch-Scoped Customer Lookup (`party-service` + Portals)

**Created**: 2026-12-31
**Status**: IMPLEMENTED

## 1. Mục tiêu
Thay thế việc giao dịch viên/quản trị viên phải copy/nhập tay `partyId` UUID trên `/accounts/open` và `/user-provisioning` bằng API tra cứu khách hàng trong đúng phạm vi chi nhánh (`BRANCH`), có phân quyền tách biệt và giảm thiểu dữ liệu cá nhân (PII minimization).

## 2. Quyền & Phân quyền
- Giữ nguyên `party:read` cho scope `SELF` (không nới lỏng hợp đồng cũ ở `V12`).
- Thêm permission mới **`party:lookup`** (`ACTIVE`) dành riêng cho scope **`BRANCH`**.
- Publish role version mới (không sửa v1/v2 bất biến):
  - `BANK_TELLER` **v3** (`20000000-0000-4000-8000-000000000005`): giữ nguyên quyền v2 + `party:lookup`.
  - `BRANCH_MANAGER` **v3** (`20000000-0000-4000-8000-000000000006`): giữ nguyên quyền v2 + `party:lookup`.

## 3. API Contract (`party-service`)
`GET /v1/customers?branchId={uuid}&q={text}&partyType={INDIVIDUAL|ORGANIZATION}&status={ACTIVE|INACTIVE}&limit={1..50}`

- Auth: Bearer JWT có audience `party-service`.
- Authorization: grant `party:lookup` scope `BRANCH` khớp chính xác `branchId` (gọi `identity-service` xác thực fail-closed; lỗi Identity trả `503`).
- Tìm kiếm: `q` tối đa 100 ký tự, escape ký tự wildcard `LIKE` (`\`, `%`, `_`), match `display_name` không phân biệt hoa thường hoặc prefix `party_id::text`.
- Response (`200 OK`): chỉ trả `partyId`, `partyType`, `status`, `displayName`, `managingBranchId`, `createdAt` (không trả `national_id_hash`, `date_of_birth`).

## 4. BFF & Frontend
- Shared package `@corebank/api-contracts/party-lookup`: validator query, parser response, helper gọi server/browser, thông báo lỗi RFC 9457.
- BFF `GET /api/customers/lookup` trên `teller-portal` (`:3002`) và `admin-portal` (`:3001`):
  - Giữ token server-side (`private, no-store`), từ chối query `branchId` từ trình duyệt (luôn inject từ env `ACCOUNT_OPENING_BRANCH_ID ?? USER_PROVISIONING_BRANCH_ID`).
- UI autocomplete `<CustomerLookupInput />`:
  - Gắn vào `teller-portal` `/accounts/open` (`account-opening-workspace.tsx`) và `/user-provisioning` (`user-provisioning-workspace.tsx` khi chọn `LINK_EXISTING_PARTY`).
  - Vẫn cho phép nhập tay UUID khi `party-service` tạm unavailable.

## 5. Ràng buộc an toàn
- Không nới lỏng `party:read` `SELF`.
- Không nhận `branchId` từ trình duyệt ở BFF.
- Không lộ `national_id_hash`, `date_of_birth` hoặc access token.
- Không có cross-schema FK.
