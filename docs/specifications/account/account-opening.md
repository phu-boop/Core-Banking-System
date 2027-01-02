# Feature Specification (IMPLEMENTED): Mở tài khoản khách hàng — Self-service & Teller-assisted có phê duyệt

**Feature Branch**: `account-opening-authorization`  
**Created**: 2026-12-23  
**Status**: IMPLEMENTED (Phase 1–4 — Teller-assisted Maker–Checker workflow, maker-only cancellation, BFF/UI, token auto-refresh, reproducible realm/seed, integration tests & runbook)
**Input**: Yêu cầu làm rõ “ai có quyền tạo tài khoản cho khách hàng” dựa trên hiện trạng repo, quy định pháp lý Việt Nam và thực tiễn vận hành ngân hàng.

> **Ghi chú trạng thái (2027-01-02):** Luồng mở tài khoản thanh toán cá nhân VND (Maker–Checker), BFF/UI Teller/Admin và tests đã có trong source. Các mục tài khoản tổ chức, joint account và eKYC thật vẫn ngoài phạm vi. Checklist đề xuất ban đầu ở Mục 11 được lưu làm lịch sử thiết kế; không dùng các checkbox tại đó làm trạng thái thực thi hiện tại. Live Keycloak/runtime verification vẫn phụ thuộc cấu hình môi trường.

---

## 1. Mục tiêu & bối cảnh

### 1.1 Bối cảnh trước triển khai (historical baseline, 2026-12-23)

Các gạch đầu dòng dưới đây ghi lại trạng thái trước khi triển khai Phase 1–4; chúng không mô tả trạng thái hiện tại.

Tại baseline ngày 2026-12-23, `Core-Banking-System`:

- Chỉ có **khách hàng tự tạo tài khoản cho chính mình** qua `POST /v1/accounts` nếu có grant `account:create` scope `SELF` khớp `partyId`.
- **Không có giao dịch viên (teller) / nhân viên quan hệ khách hàng (RM) tạo tài khoản thay khách**.
- Role `BANK_TELLER` chỉ ở trạng thái **DRAFT, not assignable** trong tài liệu phân quyền; tài liệu ghi rõ *“no teller-for-customer account creation is enabled”*.
- Chưa có:
  - Luồng **yêu cầu mở tài khoản** có trạng thái chờ duyệt.
  - **Maker-checker / four-eyes** cho mở tài khoản.
  - **Nhân viên ↔ chi nhánh** (employee-to-branch assignment) và scope `BRANCH` cho nghiệp vụ mở tài khoản.
  - Bảng lưu request/approval/audit cho quá trình mở tài khoản.
  - Hợp đồng API cho teller/admin portal (hiện teller portal đang chặn `/accounts` vì lý do chưa có backend contract).
- Luồng tạo tài khoản duy nhất “thay khách” hiện có là **retail seed nội bộ, local-only**, chỉ tạo tài khoản demo cố định `DEMO-ACC-CUST-001/002`.

### 1.2 Thực tiễn ngân hàng & pháp lý tham khảo

Theo thực tiễn vận hành ngân hàng và quy định Việt Nam:

- Khách hàng cá nhân đủ điều kiện có thể **tự mở tài khoản** tại quầy hoặc kênh số/eKYC cho chính mình.
- **Giao dịch viên / RM** được **tiếp nhận, đối chiếu giấy tờ, nhập liệu và khởi tạo yêu cầu** mở tài khoản cho khách, nhưng không tự ý hoàn tất nếu chưa qua KYC và cấp phê duyệt.
- **Cấp có thẩm quyền (trưởng phòng/chi nhánh/back-office)** phê duyệt và hoàn tất mở tài khoản theo nguyên tắc **maker-checker (4 mắt)**: người khởi tạo ≠ người phê duyệt.
- **Nhân viên IT / system admin** không được tạo tài khoản nghiệp vụ cho khách nếu không có quy trình đặc biệt, phê duyệt và audit.
- Người thứ ba/khách hàng khác không được tạo tài khoản thay khách nếu không phải người đại diện/giám hộ hợp pháp hoặc có ủy quyền hợp lệ.
- Không được mở tài khoản theo **danh sách khách hàng lập sẵn**; phải xác minh danh tính/KYC và bảo mật thông tin khách hàng.
- Tại Việt Nam, **Thông tư 17/2024/TT-NHNN** (hiệu lực từ 01/7/2024, thay thế Thông tư 23/2014/TT-NHNN) quy định điều kiện, hồ sơ, thủ tục mở tài khoản thanh toán; cá nhân từ đủ 15 tuổi có thể mở tài khoản, người chưa đủ 15 tuổi/hạn chế năng lực hành vi dân sự mở qua người đại diện/giám hộ; tổ chức mở qua người đại diện hợp pháp.

> **Lưu ý pháp lý:** Tài liệu chỉ tóm tắt từ nguồn tra cứu, không phải tư vấn pháp lý. Khi triển khai production cần đối chiếu bản gốc Thông tư 17/2024/TT-NHNN, Thông tư 23/2014/TT-NHNN (được sửa đổi) và quy định nội bộ từng ngân hàng.

Nguồn tham khảo:
- [Thông tư 17/2024/TT-NHNN — điều kiện mở tài khoản (MB)](https://www.mbbank.com.vn/tin-tuc/blog/tai-khoan-thanh-toan-la-gi)
- [Thủ tục mở tài khoản thanh toán — Thư Viện Pháp Luật](https://thuvienphapluat.vn/chinh-sach-phap-luat-moi/vn/ho-tro-phap-luat/tu-van-phap-luat/43679/thu-tuc-mo-tai-khoan-thanh-toan-tai-ngan-hang?rel=tin_tuc_chitietvb)
- [Thông tư 23/2014/TT-NHNN — Luật Việt Nam](https://luatvietnam.vn/tai-chinh/thong-tu-23-2014-tt-nhnn-ngan-hang-nha-nuoc-viet-nam-88932-d1.html)
- [NHNN tăng cường an toàn mở/sử dụng tài khoản thanh toán](https://tapchinganhang.gov.vn/ngan-hang-nha-nuoc-viet-nam-tang-cuong-cac-bien-phap-dam-bao-an-toan-trong-mo-va-su-dung-tai-khoan-thanh-toan-9385.html)
- [Quy trình giao dịch viên mở tài khoản (Techcombank)](https://thuvienphapluat.vn/hoi-dap-phap-luat/huong-dan-mo-tai-khoan-ngan-hang-cho-ho-kinh-doanh-online-tai-techcombank-2026-ra-sao-138079629.html)
- [Landbank — Branch Banking Services (tiếp nhận KYC, chuyển cấp phê duyệt)](https://www.landbank.com/storage/uploads/files/library/02-branch-banking-services-citizens-charter-2025-2nd-edition/02-branch-banking-services-citizens-charter-2025-2nd-edition-2026-01-16-01294d39.pdf)
- [HSBC — service officer/relationship manager/branch manager xử lý mở tài khoản](https://www.apps.asiapacific.hsbc.com/1/PA_ES_Content_Mgmt/content/bangladesh60/attachments/Citizen_Charter_Service_List.pdf)
- [FINCEN — yêu cầu xác minh danh tính khi mở tài khoản](https://www.fincen.gov/system/files/federal_register_notice/section326banks.pdf)

---

## 2. Baseline source trước triển khai (historical, 2026-12-23)

Bảng và khoảng trống dưới đây được giữ lại để giải thích quyết định thiết kế ban đầu. Trạng thái hiện tại được tóm tắt ở đầu tài liệu và trong [`plan-jan.md`](../../plans/active/plan-jan-2027-01.md).

### 2.1 Quyền tạo tài khoản tại thời điểm baseline

| Thành phần | Baseline ngày 2026-12-23 | Bằng chứng |
|---|---|---|
| API khách hàng tự tạo | `POST /v1/accounts` yêu cầu JWT + `Idempotency-Key` | `services/account-service/src/main/java/com/banking/platform/account/web/AccountController.java` |
| Authorization tạo | Phải có grant `account:create` scope `SELF`, `scopeId == partyId`; đồng thời `principal.partyId == requestedPartyId` | `AccountAuthorizationService.requireCreate` |
| Điều kiện Party | Party phải tồn tại, `ACTIVE`, `INDIVIDUAL` | `AccountService.requireActiveIndividualParty` |
| Tài khoản | `accountType=PAYMENT`, `currency=VND`, status `ACTIVE/BLOCKED/CLOSED`; `party_id` không unique → 1 Party có N tài khoản | `services/account-service/src/main/resources/db/migration/V1__create_account_tables.sql` |
| Idempotency | Bảng `account_idempotency_record`, PK `(actor, operation='ACCOUNT_CREATE', idempotency_key)`, lưu payload hash + response body | `V2__account_create_idempotency_and_audit.sql`, `AccountService.createValidated` |
| Audit | `account_audit` append-only bằng trigger; chỉ action `ACCOUNT_CREATE` | `V2__account_create_idempotency_and_audit.sql` |
| Retail seed | `POST /internal/v1/accounts/retail-seeds` cần client role `account-service:account-retail-seed-create`; chỉ local, tài khoản cố định | `RetailSeedAccountController`, `AccountAuthorizationService.requireRetailSeedCreate` |
| Phân quyền tài liệu | `BANK_TELLER` (`branch:read`, `account:create`, `transfer:submit`) là **DRAFT; not assignable**; không bật teller-for-customer | `docs/database/AUTHORIZATION-DATA-DICTIONARY.md` |
| Teller portal | Chưa có luồng mở tài khoản; trang `/accounts` bị chặn do chưa có backend contract | Ghi nhận trong baseline ban đầu |

### 2.2 Khoảng trống tại baseline ban đầu (historical; không phải backlog hiện tại)

Các mục 1–5 đã được xử lý trong Phase 1–4; customer lookup có trang riêng ở Teller `/customers`. Xác minh KYC/eKYC thực, chính sách consent/retention và live Keycloak configuration vẫn là phụ thuộc vận hành hoặc ngoài phạm vi.

1. Không có vai trò/nguồn quyền cho teller/RM tạo yêu cầu mở tài khoản cho khách.
2. Không có luồng phê duyệt maker-checker, không có trạng thái request.
3. Không có employee-to-branch assignment; chưa có grant scope `BRANCH` cho nhân viên mở tài khoản.
4. Không có API tra cứu khách hàng theo chi nhánh (teller customer lookup bị chặn).
5. Không có bảng lưu request/decision/audit mở tài khoản.
6. Không có KYC reference/customer consent trong luồng tạo tài khoản.
7. Không có kênh teller/admin client (`core-banking-teller`, `core-banking-admin` mới là đề xuất, chưa xác minh trong realm).
8. Không có test/CI cho luồng teller mở tài khoản.

---

## 3. Phạm vi (Scope)

### 3.1 In scope — Phase 1–4 (implemented)

- **Khách hàng cá nhân (retail)** tự mở tài khoản cho chính mình: giữ nguyên `POST /v1/accounts` và quyền `account:create SELF`.
- **Teller/RM** có grant scope `BRANCH` được **khởi tạo yêu cầu mở tài khoản** cho khách hàng cá nhân thuộc phạm vi chi nhánh.
- **Cấp phê duyệt (Branch Manager/Operations Approver)** có grant scope `BRANCH` được **APPROVE/REJECT** yêu cầu; khi APPROVE thì hệ thống tạo tài khoản và hoàn tất trong cùng transaction.
- Nguyên tắc **maker-checker**: người tạo request không được tự phê duyệt.
- Idempotency cho tạo request và quyết định.
- Audit append-only cho mọi hành động.
- Không tạo tài khoản trước khi được phê duyệt.
- Vẫn hỗ trợ **nhiều tài khoản/Party**, tiền tệ **VND**, loại **PAYMENT**.
- Backend API, Teller BFF/UI (`/accounts/open`), Admin BFF/UI (`/accounts/approvals`), customer lookup branch-scoped (`/customers`), integration tests và runbook.
- Maker được hủy request `PENDING_APPROVAL` của chính mình bằng API cancel; backend kiểm tra grant, khóa request, ghi audit và hỗ trợ idempotent retry.

### 3.2 Out of scope — Phase 1

- Mở tài khoản cho **tổ chức/doanh nghiệp** (hiện `AccountService` chỉ chấp nhận `INDIVIDUAL`; cần thiết kế Party/Corporate riêng).
- Tài khoản **joint account**, tài khoản cho người chưa đủ 15 tuổi/người giám hộ/đại diện pháp lý (cần mô hình quan hệ đại diện trong Party).
- Tích hợp KYC/eKYC thật (chỉ lưu `kycReference` và yêu cầu xác minh trước khi request).
- Ghi có/ghi nợ, số dư, ledger, tiền mặt, thẻ, hạn mức.
- Thay đổi luồng retail seed hiện tại (giữ nguyên local-only).
- Cấp phát Keycloak client/role tự động (là điều kiện triển khai, không phải code feature).
- Tự động hóa hoàn toàn quy trình pháp lý/giấy tờ.

---

## 4. Vai trò & ma trận phân quyền (TO-BE, IMPLEMENTED)

### 4.1 Danh sách actor

| Actor | Mô tả | Có được tạo tài khoản? |
|---|---|---|
| **Retail Customer** | Khách hàng cá nhân có Identity mapping active tới Party | **Có**, chỉ cho chính Party của mình qua `POST /v1/accounts` (`account:create SELF`) |
| **Teller / RM (Initiator)** | Nhân viên chi nhánh có Identity mapping active + grant `account-opening:request` scope `BRANCH` | **Có**, được tạo **yêu cầu** mở tài khoản cho khách trong chi nhánh được cấp; **không** tạo tài khoản trực tiếp, **không** tự duyệt |
| **Branch Approver / Manager** | Nhân viên có grant `account-opening:approve` scope `BRANCH` | **Có**, được APPROVE/REJECT yêu cầu thuộc chi nhánh; khi APPROVE hệ thống tạo tài khoản; **không** duyệt yêu cầu do chính mình tạo |
| **Branch Read/Auditor** | Có grant `account-opening:read` scope `BRANCH` (hoặc auditor) | Chỉ xem request/trạng thái trong chi nhánh; không tạo/duyệt |
| **Operations/Back-office (nếu tách)** | Có grant phê duyệt theo chi nhánh | Có thể là approver nếu được cấp; vẫn áp dụng maker-checker |
| **IT / System Admin / Platform Admin** | Quản trị kỹ thuật, không có business grant | **Không** được tạo/duyệt tài khoản nghiệp vụ; không có wildcard |
| **Khách hàng khác / người thứ ba** | Không phải chủ Party, không phải đại diện hợp pháp | **Không** |
| **Service client nội bộ** | `identity-provisioner` seed | Chỉ seed local cố định qua endpoint riêng; **không** dùng cho nghiệp vụ thật |
| **Người chưa xác thực / token sai audience** | Không có JWT hợp lệ | **Không** (401/403) |

### 4.2 Ma trận quyền đã triển khai

| Hành động | Permission | Scope bắt buộc | Ghi chú |
|---|---|---|---|
| Khách tự tạo tài khoản | `account:create` (đã có) | `SELF`, `scopeId = partyId` | Giữ nguyên hành vi hiện tại; `principal.partyId` phải khớp |
| Tạo yêu cầu mở tài khoản (teller) | `account-opening:request` (**mới**) | `BRANCH`, `scopeId = branchId` | Request body phải có `branchId`; phải khớp grant |
| Xem request/list | `account-opening:read` (**mới**) | `BRANCH` | Chỉ thấy request thuộc branch được cấp |
| Phê duyệt/từ chối | `account-opening:approve` (**mới**) | `BRANCH` | Phải cùng branch với request; `actor != initiator` |
| Tạo tài khoản sau duyệt | Nội bộ trong service, không expose permission | — | Chỉ xảy ra trong transaction APPROVE của `account-service` |
| Xem audit mở tài khoản | `audit:read` (hiện có ở audit-service) hoặc `account-opening:read` | `BRANCH` | Không expose audit cho khách |

### 4.3 Quy tắc phân quyền bắt buộc

- **REQ-AUTH-001**: Mọi authorization phải resolve qua Identity principal (`/internal/v1/principals`) và grant trả về; **không** tin claim tự khai trong JWT của client.
- **REQ-AUTH-002**: Token phải có audience `account-service` (và theo ADR-013 cần thêm audience `identity-service` để resolve principal).
- **REQ-AUTH-003**: Không dùng lại `account:create` cho scope `BRANCH`; permission `account:create` hiện được thiết kế và test là `SELF`-bound. Tạo permission mới để tránh phá vỡ hành vi hiện tại.
- **REQ-AUTH-004**: Không có permission wildcard, không kế thừa ngầm; `PLATFORM_ADMIN` không có quyền nghiệp vụ.
- **REQ-AUTH-005**: `BRANCH` scope của nhân viên phải được cấp qua Identity (role assignment hoặc grant active); cần thiết lập **employee identity ↔ branch** trước khi bật tính năng.
- **REQ-AUTH-006**: Teller/approver phải có Identity mapping active; nếu Identity không hoạt động/không resolve được → **deny/503**, không fallback sang claim hay cho qua.

---

## 5. Quy tắc nghiệp vụ (Business Rules)

- **BR-001**: Tài khoản chỉ được tạo khi:
  1. Khách tự tạo hợp lệ (`account:create SELF` + Party ACTIVE INDIVIDUAL), **hoặc**
  2. Request mở tài khoản đã được APPROVE bởi người khác người tạo, đúng branch, và việc tạo tài khoản thành công.
- **BR-002**: Tài khoản tạo ra luôn có `accountType=PAYMENT`, `currency=VND`, `status=ACTIVE` (theo `account` table hiện tại), trừ khi tương lai có thêm trạng thái mở mới.
- **BR-003**: `accountNumber` phải khớp regex hiện tại `[A-Za-z0-9-]{6,34}` (theo `AccountService.create`), trim trước khi lưu; unique toàn hệ thống (`account_number_unique`).
- **BR-004**: Party phải tồn tại, `partyType=INDIVIDUAL`, `status=ACTIVE`; kiểm tra tại thời điểm tạo request **và** revalidate trước khi tạo tài khoản khi approve (nếu Party bị khóa/inactive → reject/422, không tạo tài khoản).
- **BR-005**: Request mở tài khoản phải có `branchId`, `partyId`, `accountNumber`, `kycReference`, `customerRequestReference` (mã/giấy đề nghị/consent của khách), `reason/note` (tùy chọn).
- **BR-006**: `branchId` của request phải khớp grant `BRANCH` của người tạo; người duyệt phải có grant `BRANCH` khớp `branchId` của request.
- **BR-007**: **Maker-checker**: `initiator_user_id` (hoặc actor subject) phải khác `decided_by_user_id`; nếu trùng → 403/409, không cho duyệt.
- **BR-008**: Không tạo tài khoản ở bước request; chỉ tạo trong transaction phê duyệt APPROVE.
- **BR-009**: Request có thể bị REJECT với lý do bắt buộc; trạng thái REJECTED là terminal.
- **BR-010**: APPROVE là terminal thành công (`COMPLETED`) sau khi tài khoản được tạo; nếu tạo tài khoản lỗi (trùng số tài khoản, Party không hợp lệ, DB lỗi) thì transaction rollback, request giữ trạng thái có thể retry (`PENDING_APPROVAL` hoặc `FAILED_RETRYABLE` — cần chốt, đề xuất giữ `PENDING_APPROVAL` và trả lỗi để người duyệt retry an toàn bằng idempotency).
- **BR-011**: Không cho phép sửa/xóa request/decision/audit đã ghi; audit append-only.
- **BR-012**: Idempotency bắt buộc cho tạo request và quyết định:
  - Cùng actor + operation + key + payload giống → replay response cũ.
  - Cùng key khác payload → `409 Conflict`.
  - Key đang xử lý → `409 In Progress`.
  - Key giới hạn 1–128 ký tự, trim.
- **BR-013**: Danh sách/chi tiết trả account number đã mask (`****` + 4 số cuối) cho khách; với nhân viên có thể trả đầy đủ nếu được duyệt policy, nhưng mặc định mask và có audit đọc.
- **BR-014**: Không cho tạo tài khoản theo danh sách khách hàng lập sẵn; mỗi request gắn một khách hàng/Party cụ thể, có `customerRequestReference`/KYC reference.
- **BR-015**: Một Party được phép có nhiều tài khoản (không thêm unique `party_id`); chỉ unique `account_number`.
- **BR-016**: Không thực hiện HTTP call tới Party/Identity **bên trong transaction ghi DB** của bước tạo request/approve. Thực hiện resolve/validate trước khi mở transaction ghi (hoặc dùng transaction ngắn tách biệt) để tránh giữ lock/connection lâu và tránh rollback không mong muốn.
- **BR-017**: Tất cả request/decision phải có `X-Correlation-Id` (thống nhất tên header, không dùng `X-Correlation-ID`) và lưu vào audit.

---

## 6. Thiết kế API (IMPLEMENTED)

> Contract dưới đây được triển khai tại `account-service` với base path `/v1/account-opening-requests`, bao gồm endpoint maker-only hủy request đang chờ duyệt.

### 6.1 Giữ nguyên endpoint hiện có

#### `POST /v1/accounts` — Khách hàng tự tạo tài khoản cho mình

- Authorization: JWT + Identity grant `account:create` scope `SELF` khớp `partyId`.
- Header: `Idempotency-Key` (bắt buộc), `X-Correlation-Id` (khuyến nghị).
- Body:
```json
{
  "partyId": "uuid",
  "accountNumber": "0123456789"
}
```
- Response `201 Created`:
```json
{
  "accountId": "uuid",
  "accountNumber": "0123456789",
  "partyId": "uuid",
  "accountType": "PAYMENT",
  "status": "ACTIVE",
  "currency": "VND",
  "createdAt": "2026-12-23T10:00:00Z",
  "updatedAt": "2026-12-23T10:00:00Z"
}
```
- Lỗi: `400` invalid, `401` unauthenticated, `403` missing grant/party mismatch, `409` duplicate account number/idempotency conflict/in-progress, `422` Party không ACTIVE/INDIVIDUAL, `503` Party service unavailable.

> Không thay đổi contract hiện tại trong Phase 1 để tránh phá vỡ frontend internet-banking/tests hiện có. Nếu muốn thêm KYC cho self-service, làm ở phase sau với field optional và backward-compatible.

### 6.2 Endpoint mới cho teller/approver

#### `POST /v1/account-opening-requests` — Tạo yêu cầu mở tài khoản

- Authorization: JWT + grant `account-opening:request` scope `BRANCH`, `scopeId == body.branchId`.
- Header: `Idempotency-Key` (bắt buộc), `X-Correlation-Id`.
- Body:
```json
{
  "partyId": "uuid",
  "branchId": "uuid",
  "accountNumber": "0123456789",
  "kycReference": "KYC-2026-000123",
  "customerRequestReference": "REQ-2026-000123",
  "note": "Khách mở thêm tài khoản thanh toán"
}
```
- Response `201 Created`:
```json
{
  "requestId": "uuid",
  "status": "PENDING_APPROVAL",
  "partyId": "uuid",
  "branchId": "uuid",
  "accountNumber": "0123456789",
  "accountType": "PAYMENT",
  "currency": "VND",
  "kycReference": "KYC-2026-000123",
  "customerRequestReference": "REQ-2026-000123",
  "initiator": {
    "userId": "uuid",
    "actor": "issuer/subject"
  },
  "createdAt": "2026-12-23T10:00:00Z",
  "updatedAt": "2026-12-23T10:00:00Z"
}
```
- Lỗi: `400` validation, `403` thiếu grant/branch mismatch, `409` idempotency conflict/duplicate account number (nếu kiểm tra sớm), `422` Party không hợp lệ/KYC reference thiếu, `503` Identity/Party unavailable.

#### `GET /v1/account-opening-requests/{requestId}` — Xem chi tiết request

- Authorization: grant `account-opening:read` hoặc `account-opening:request`/`account-opening:approve` scope `BRANCH` khớp `branchId` của request (hoặc người tạo request đó).
- Response `200`: cùng schema trên + decision info nếu có:
```json
{
  "requestId": "uuid",
  "status": "COMPLETED",
  "accountId": "uuid",
  "decision": {
    "decision": "APPROVE",
    "decidedBy": { "userId": "uuid", "actor": "issuer/subject" },
    "reason": "Hồ sơ hợp lệ",
    "decidedAt": "2026-12-23T10:05:00Z"
  }
}
```
- Lỗi: `404` not found/không thuộc branch scope (nên trả 404 để tránh lộ dữ liệu), `403`.

#### `GET /v1/account-opening-requests?branchId=&status=&page=&size=` — Danh sách request

- Authorization: `account-opening:read` scope `BRANCH`; nếu không truyền `branchId`, chỉ trả các branch caller có grant (hoặc bắt buộc `branchId` khớp grant — đề xuất bắt buộc `branchId` để rõ ràng).
- Validation: `page >= 0`, `1 <= size <= 100`; `status` thuộc enum hợp lệ.
- Response `200`:
```json
{
  "items": [ /* AccountOpeningRequestSummary */ ],
  "page": 0,
  "size": 20,
  "total": 1
}
```

#### `POST /v1/account-opening-requests/{requestId}/decisions` — Phê duyệt / từ chối

- Authorization: JWT + grant `account-opening:approve` scope `BRANCH` khớp `branchId` của request.
- Header: `Idempotency-Key` (bắt buộc; hoặc hỗ trợ cả body `idempotencyKey` theo pattern corporate nhưng ưu tiên header). `X-Correlation-Id`.
- Body:
```json
{
  "decision": "APPROVE",
  "reason": "Đã đối chiếu KYC và giấy tờ hợp lệ"
}
```
  hoặc:
```json
{
  "decision": "REJECT",
  "reason": "Thiếu giấy tờ định danh hợp lệ"
}
```
- Hành vi:
  - Khóa request bằng `SELECT ... FOR UPDATE`.
  - Kiểm tra status `PENDING_APPROVAL`.
  - Kiểm tra `decided_by != initiator` (maker-checker).
  - Kiểm tra branch grant khớp request branch.
  - `REJECT`: cập nhật `REJECTED`, lưu reason, audit, complete idempotency → `200` response.
  - `APPROVE`: revalidate Party ACTIVE INDIVIDUAL (trước transaction ghi hoặc theo thiết kế BR-016), tạo account trong `account_schema.account` với accountNumber đã trim, ghi `account_audit` action `ACCOUNT_CREATE` (hoặc action riêng `ACCOUNT_OPENING_APPROVE` nếu migration mở rộng CHECK), cập nhật request `COMPLETED` + `accountId`, lưu audit request, complete idempotency → `200` response `COMPLETED`.
  - Nếu tạo account lỗi (duplicate number, Party invalid, DB error): rollback toàn bộ transaction; request vẫn `PENDING_APPROVAL`; trả lỗi `409/422/500`; retry với cùng idempotency key an toàn.
- Response `200`:
```json
{
  "requestId": "uuid",
  "status": "COMPLETED",
  "accountId": "uuid",
  "accountNumber": "0123456789",
  "partyId": "uuid",
  "branchId": "uuid",
  "decision": {
    "decision": "APPROVE",
    "decidedBy": { "userId": "uuid", "actor": "issuer/subject" },
    "reason": "Đã đối chiếu KYC và giấy tờ hợp lệ",
    "decidedAt": "2026-12-23T10:05:00Z"
  }
}
```
- Lỗi: `400` invalid decision/reason, `403` self-approval/branch mismatch/missing grant, `404` not found/out of scope, `409` idempotency conflict/request không còn `PENDING_APPROVAL`/duplicate account number, `422` Party invalid, `503` dependency unavailable.

#### `POST /v1/account-opening-requests/{requestId}/cancel` — IMPLEMENTED

- Chỉ người tạo request, khi `PENDING_APPROVAL`, có grant `account-opening:request`; chuyển `CANCELLED`, ghi audit append-only.
- Idempotency operation `ACCOUNT_OPENING_CANCEL`; retry cùng payload trả response cũ.
- BFF Teller same-origin: `POST /api/account-opening/requests/{requestId}`.
- Nút hủy inline chỉ hiển thị cho request `PENDING_APPROVAL`.

### 6.3 Enum trạng thái request

| Status | Ý nghĩa | Terminal? |
|---|---|---|
| `PENDING_APPROVAL` | Đã tạo, chờ người duyệt | Không |
| `APPROVED` | (Nội bộ khi đang xử lý; có thể không expose nếu tạo account cùng transaction) | Không |
| `REJECTED` | Bị từ chối, có reason | Có |
| `COMPLETED` | Đã tạo tài khoản thành công, có `accountId` | Có |
| `CANCELLED` | Maker hủy request còn chờ duyệt | Có |
| `FAILED_RETRYABLE` | (Tùy chọn) lỗi hạ tầng sau khi approve; ưu tiên giữ `PENDING_APPROVAL` + rollback | Không |

### 6.4 Idempotency & error model

- Header `Idempotency-Key` bắt buộc cho `POST` tạo request, `POST` decision và `POST` cancel.
- Lưu `(actor, operation, key, payload_hash, response_body, created_at)`; operation lần lượt là `ACCOUNT_OPENING_REQUEST`, `ACCOUNT_OPENING_DECISION` và `ACCOUNT_OPENING_CANCEL`.
- Lỗi trả theo ProblemDetail; `AccountExceptionHandler` ánh xạ trạng thái/mã lỗi, ví dụ `ACCOUNT_OPENING.INVALID_STATE` (409), `ACCOUNT_OPENING.REQUEST_NOT_MAKER` (403) và `ACCOUNT_OPENING.REQUEST_NOT_FOUND` (404).
- Không trả stack trace/chi tiết nội bộ/secret.

---

## 7. Thiết kế dữ liệu (IMPLEMENTED)

### 7.1 Migration mới `services/account-service/src/main/resources/db/migration/V3__create_account_opening_workflow.sql`

> Mô tả schema thiết kế ban đầu; workflow hiện được quản lý bằng các migration account-service V3 và V5. Không dùng FK xuyên schema; `branch_id`, `party_id` là logical reference.

```sql
CREATE TABLE account_schema.account_opening_request (
    request_id UUID PRIMARY KEY,
    party_id UUID NOT NULL,
    branch_id UUID NOT NULL,
    account_number VARCHAR(34) NOT NULL,
    account_type VARCHAR(16) NOT NULL CHECK (account_type = 'PAYMENT'),
    currency VARCHAR(3) NOT NULL CHECK (currency = 'VND'),
    status VARCHAR(20) NOT NULL CHECK (status IN (
        'PENDING_APPROVAL', 'REJECTED', 'COMPLETED', 'CANCELLED'
    )),
    kyc_reference VARCHAR(128) NOT NULL CHECK (length(kyc_reference) > 0),
    customer_request_reference VARCHAR(128) NOT NULL CHECK (length(customer_request_reference) > 0),
    note VARCHAR(500),
    initiator_user_id UUID NOT NULL,
    initiator_actor TEXT NOT NULL CHECK (length(initiator_actor) > 0),
    decided_by_user_id UUID,
    decided_by_actor TEXT,
    decision VARCHAR(16) CHECK (decision IS NULL OR decision IN ('APPROVE', 'REJECT')),
    decision_reason VARCHAR(500),
    decided_at TIMESTAMPTZ,
    account_id UUID,
    correlation_id TEXT NOT NULL CHECK (length(correlation_id) > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT account_opening_decision_pair CHECK (
        (status = 'PENDING_APPROVAL' AND decision IS NULL)
        OR (status = 'REJECTED' AND decision = 'REJECT' AND decided_by_user_id IS NOT NULL)
        OR (status = 'COMPLETED' AND decision = 'APPROVE' AND decided_by_user_id IS NOT NULL AND account_id IS NOT NULL)
        OR (status = 'CANCELLED')
    )
);

CREATE INDEX account_opening_request_branch_status_idx
    ON account_schema.account_opening_request (branch_id, status, created_at);
CREATE INDEX account_opening_request_party_idx
    ON account_schema.account_opening_request (party_id, created_at);
CREATE INDEX account_opening_request_account_number_idx
    ON account_schema.account_opening_request (account_number);

CREATE TABLE account_schema.account_opening_idempotency_record (
    actor TEXT NOT NULL CHECK (length(actor) > 0),
    operation VARCHAR(32) NOT NULL CHECK (operation IN (
        'ACCOUNT_OPENING_REQUEST', 'ACCOUNT_OPENING_DECISION'
    )),
    idempotency_key TEXT NOT NULL CHECK (length(idempotency_key) BETWEEN 1 AND 128),
    payload_hash CHAR(64) NOT NULL CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    response_body JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (actor, operation, idempotency_key)
);

CREATE TABLE account_schema.account_opening_audit (
    audit_id UUID PRIMARY KEY,
    request_id UUID NOT NULL REFERENCES account_schema.account_opening_request (request_id),
    party_id UUID NOT NULL,
    branch_id UUID NOT NULL,
    actor TEXT NOT NULL CHECK (length(actor) > 0),
    actor_user_id UUID,
    action VARCHAR(32) NOT NULL CHECK (action IN (
        'REQUEST_CREATED', 'REQUEST_APPROVED', 'REQUEST_REJECTED',
        'REQUEST_CANCELLED', 'ACCOUNT_CREATED'
    )),
    result VARCHAR(16) NOT NULL CHECK (result IN ('SUCCESS', 'DENIED', 'FAILED')),
    correlation_id TEXT NOT NULL CHECK (length(correlation_id) > 0),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX account_opening_audit_request_idx
    ON account_schema.account_opening_audit (request_id, occurred_at);

CREATE OR REPLACE FUNCTION account_schema.prevent_account_opening_audit_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Account opening audit records are append-only';
END;
$$;

CREATE TRIGGER account_opening_audit_append_only
    BEFORE UPDATE OR DELETE ON account_schema.account_opening_audit
    FOR EACH ROW
    EXECUTE FUNCTION account_schema.prevent_account_opening_audit_mutation();

GRANT SELECT, INSERT, UPDATE ON account_schema.account_opening_request TO account_service_app;
GRANT SELECT, INSERT, UPDATE ON account_schema.account_opening_idempotency_record TO account_service_app;
GRANT SELECT, INSERT ON account_schema.account_opening_audit TO account_service_app;
```

### 7.2 Ghi chú dữ liệu

- Có thể cân nhắc thêm `UNIQUE (account_number)` cho request đang `PENDING_APPROVAL` để tránh 2 request cùng số tài khoản; nếu thêm partial unique index:
  ```sql
  CREATE UNIQUE INDEX account_opening_request_pending_number_unique
      ON account_schema.account_opening_request (account_number)
      WHERE status = 'PENDING_APPROVAL';
  ```
  Tuy nhiên cần tính đến request bị reject/cancel rồi tạo lại; partial unique giúp tránh trùng số tài khoản trước khi approve.
- Không thêm cột `party_id` unique vào `account`; giữ quan hệ 1 Party : N tài khoản.
- Account number lưu trong request có thể là dữ liệu nhạy cảm; API list trả masked; audit không lưu full number (chỉ `request_id`/`account_id`).
- Migration `V2` hiện có `account_audit` chỉ cho action `ACCOUNT_CREATE`; nếu muốn ghi audit account creation từ luồng approval vào bảng đó cần mở rộng CHECK hoặc dùng `account_opening_audit` + `account_audit` cho `ACCOUNT_CREATE`. Đề xuất: khi approve tạo account, vẫn gọi `repository.recordCreated(...)` để có `account_audit` action `ACCOUNT_CREATE` (không đổi schema V2) và ghi thêm `account_opening_audit` action `ACCOUNT_CREATED`.

---

## 8. Thiết kế Authorization chi tiết (IMPLEMENTED)

### 8.1 Permission & Role Version (historical proposal)

Các role/version bên dưới là phương án thiết kế ban đầu, không phải nguồn xác thực trạng thái assignment hiện tại. Role/grant thực tế cần được kiểm tra trên Identity DB và realm của môi trường chạy.

Đề xuất thêm vào `identity_schema.permission_catalog` (migration identity V13+):

| Permission code | Status đề xuất | Mô tả |
|---|---|---|
| `account-opening:request` | `ACTIVE` (khi role version được publish) hoặc `RESTRICTED` nếu muốn kiểm soát riêng | Tạo yêu cầu mở tài khoản cho khách trong branch |
| `account-opening:approve` | `RESTRICTED` hoặc `ACTIVE` theo quyết định vận hành | Phê duyệt/từ chối yêu cầu mở tài khoản |
| `account-opening:read` | `ACTIVE` | Xem request/trạng thái trong branch |

Role Version đề xuất (không sửa version đã publish — published immutable, phải tạo version mới):

- `BANK_TELLER` version mới (ví dụ v4) gồm: `branch:read`, `account-opening:request`, `account-opening:read`.
  - **Không** đưa `account:create` vào role này vì `account:create` hiện yêu cầu scope `SELF`; branch scope sẽ không hoạt động và gây hiểu nhầm.
- `BRANCH_MANAGER` version mới gồm: `branch:read`, `account-opening:approve`, `account-opening:read`, `account-opening:request` (nếu manager cũng tạo request) và `account:manage` nếu cần quản lý trạng thái tài khoản.
  - Nếu manager tạo request thì vẫn không được tự approve request của mình (BR-007).
- Không seed Role Assignment tự động; hiện Admin Portal có workflow Roles & Permissions maker-checker. Việc gán grant cho Teller vẫn phải được cấp theo branch scope và xác minh tại backend.

### 8.2 Employee ↔ Branch

- **Điều kiện tiên quyết**: cần có cách gán nhân viên vào chi nhánh. Đề xuất dùng Identity grant scope `BRANCH` với `scopeId=branchId`; không cần bảng mới nếu mô hình grant đáp ứng.
- Nếu muốn lưu employee profile riêng (mã nhân viên, chức danh, chi nhánh) thì cần thiết kế thêm ở Identity/HR service — ngoài phạm vi Phase 1; Phase 1 dựa trên grant `BRANCH` + active Identity mapping.
- Branch ID phải được xác thực là branch tồn tại/ACTIVE (gọi branch-service hoặc lưu snapshot/validate ở request time). Nếu không gọi được branch-service → `503`, không cho tạo request.
- **Không** cho phép nhân viên thao tác ngoài branchId được cấp dù biết ID chi nhánh khác.

### 8.3 Luồng resolve quyền trong account-service

```mermaid
sequenceDiagram
    participant C as Client (Teller/Approver)
    participant A as account-service
    participant ID as identity-service
    participant P as party-service
    participant B as branch-service

    C->>A: POST /v1/account-opening-requests (Bearer)
    A->>A: JwtDecoder (issuer/audience/subject)
    A->>ID: GET /internal/v1/principals (Bearer user)
    ID-->>A: userId, partyId, grants
    A->>A: Tìm grant account-opening:request scope BRANCH == branchId
    alt Thiếu grant/sai branch
        A-->>C: 403
    end
    A->>P: GET party (service/user) - kiểm tra ACTIVE INDIVIDUAL
    P-->>A: party info
    A->>B: GET branch - kiểm tra ACTIVE
    B-->>A: branch info
    A->>A: Tạo request PENDING_APPROVAL + audit (transaction ghi)
    A-->>C: 201 Created
```

> Lưu ý BR-016: các lời gọi Identity/Party/Branch nên hoàn tất **trước** khi mở transaction ghi DB; transaction ghi chỉ gồm insert request/audit/idempotency.

---

## 9. Luồng nghiệp vụ chi tiết

### 9.1 Khách hàng tự mở tài khoản (giữ nguyên)

```mermaid
sequenceDiagram
    participant C as Customer/BFF
    participant A as account-service
    participant ID as identity-service
    participant P as party-service
    participant DB as account_schema

    C->>A: POST /v1/accounts (Bearer, Idempotency-Key)
    A->>A: JwtDecoder
    A->>ID: resolve principal (Bearer)
    ID-->>A: userId, partyId, grants
    A->>A: require account:create SELF scopeId == partyId
    A->>P: validate ACTIVE INDIVIDUAL party
    P-->>A: OK
    A->>DB: idempotency reserve + insert account + audit + complete (1 tx)
    A-->>C: 201 AccountResponse
```

### 9.2 Teller tạo yêu cầu mở tài khoản

```mermaid
sequenceDiagram
    participant T as Teller Portal/BFF
    participant A as account-service
    participant ID as identity-service
    participant P as party-service
    participant B as branch-service
    participant DB as account_schema

    T->>A: POST /v1/account-opening-requests (Bearer, Idempotency-Key)
    A->>ID: resolve principal
    ID-->>A: grants (account-opening:request BRANCH=branchId)
    A->>A: validate branch scope + body
    A->>P: validate party ACTIVE INDIVIDUAL
    A->>B: validate branch ACTIVE
    A->>DB: insert request PENDING_APPROVAL + audit REQUEST_CREATED + idempotency
    A-->>T: 201 requestId/status
```

- Nếu Idempotency-Key replay: trả response cũ nếu payload khớp; `409` nếu khác.
- Nếu thiếu KYC/customerRequestReference → `400/422`.
- Không tạo account nào ở bước này.

### 9.3 Approver duyệt thành công (maker-checker)

```mermaid
sequenceDiagram
    participant M as Branch Manager/Admin Portal
    participant A as account-service
    participant ID as identity-service
    participant P as party-service
    participant DB as account_schema

    M->>A: POST /v1/account-opening-requests/{id}/decisions (Bearer, Idempotency-Key, APPROVE)
    A->>ID: resolve principal
    ID-->>A: grants (account-opening:approve BRANCH=branchId)
    A->>A: validate grant + branch matches request
    A->>P: revalidate party ACTIVE INDIVIDUAL (before tx)
    P-->>A: OK
    A->>DB: BEGIN TX
    A->>DB: SELECT request FOR UPDATE
    A->>A: check status=PENDING_APPROVAL
    A->>A: check decided_by_user_id != initiator_user_id
    A->>DB: INSERT account (status ACTIVE, PAYMENT, VND)
    A->>DB: INSERT account_audit ACCOUNT_CREATE
    A->>DB: UPDATE request status COMPLETED, decision APPROVE, account_id
    A->>DB: INSERT account_opening_audit REQUEST_APPROVED + ACCOUNT_CREATED
    A->>DB: complete idempotency record
    A->>DB: COMMIT
    A-->>M: 200 COMPLETED + accountId
```

- **Transaction boundary**: toàn bộ từ lock request → tạo account → update request → audit → idempotency trong **một transaction**; nếu bất kỳ bước nào lỗi → rollback, request giữ `PENDING_APPROVAL`, không có account mồ côi.
- **Concurrency**: hai approver cùng lúc → `FOR UPDATE` đảm bảo một người thắng; người sau thấy status đã `COMPLETED` → trả `409`/idempotent replay nếu cùng key.
- **Maker-checker**: nếu approver là chính người tạo → `403`/`409`; không ghi decision thành công.

### 9.4 Approver từ chối

```mermaid
sequenceDiagram
    participant M as Approver
    participant A as account-service
    participant DB as account_schema

    M->>A: POST .../decisions {decision: REJECT, reason}
    A->>A: auth + branch scope + maker-checker
    A->>DB: BEGIN TX
    A->>DB: SELECT request FOR UPDATE
    A->>DB: UPDATE request REJECTED, decision REJECT, reason, decidedBy
    A->>DB: INSERT audit REQUEST_REJECTED
    A->>DB: complete idempotency
    A->>DB: COMMIT
    A-->>M: 200 REJECTED
```

### 9.5 Lỗi & rollback khi APPROVE

```mermaid
flowchart TD
    S[APPROVE request] --> V{Party còn ACTIVE INDIVIDUAL?}
    V -- Không --> E1[422 AccountOwnerNotEligible, không tạo account]
    V -- Có --> L[Lock request FOR UPDATE]
    L --> S2{Status PENDING_APPROVAL?}
    S2 -- Không --> E2[409 Invalid state]
    S2 -- Có --> MC{Approver != Initiator?}
    MC -- Không --> E3[403 Maker-checker violation]
    MC -- Có --> C[Insert account]
    C --> D{Duplicate account number / DB error?}
    D -- Có --> RB[ROLLBACK toàn bộ, request giữ PENDING_APPROVAL, trả 409/500]
    D -- Không --> OK[Update COMPLETED + audit + idempotency]
    OK --> COMMIT[COMMIT]
```

---

## 10. Kiểm thử (Test Plan)

### 10.1 Unit tests (`AccountOpeningAuthorizationService`, `AccountOpeningService`)

- `account-opening:request`:
  - Có grant `BRANCH` đúng branch → pass.
  - Thiếu grant → 403.
  - Grant branch khác → 403.
  - Customer token không có branch grant → 403.
  - Identity principal inactive/không resolve → 403/503, không fallback claim.
  - Request thiếu `kycReference`/`customerRequestReference` → 400/422.
  - Party không tồn tại/inactive/organization → 422.
- `account-opening:approve`:
  - Approver cùng branch → pass.
  - Approver khác branch → 403.
  - Approver là người tạo (cùng userId/subject) → 403/409.
  - Request không `PENDING_APPROVAL` → 409.
  - Thiếu grant `account-opening:approve` → 403.
  - Branch service/Party service unavailable → 503.
- Idempotency:
  - Cùng key + payload → replay response.
  - Cùng key + khác payload → 409.
  - Request đang xử lý → 409.
  - Key rỗng/quá 128 ký tự → 400.
- Validation:
  - `accountNumber` regex `[A-Za-z0-9-]{6,34}`, trim.
  - `reason` bắt buộc khi REJECT; giới hạn độ dài.
  - `status` enum, pagination bounds.

### 10.2 Integration tests (Postgres thật/Testcontainers nếu có)

- Migration V3 chạy sạch trên schema hiện có; trigger audit chặn UPDATE/DELETE.
- Tạo request → không có row `account`.
- Approve → có row `account` + `account_audit` + request `COMPLETED` + `account_opening_audit`.
- Approve trùng lặp cùng idempotency key → replay, không tạo 2 account.
- Hai approve đồng thời → một thành công, một 409; chỉ 1 account.
- Duplicate `account_number` → rollback toàn bộ, request vẫn `PENDING_APPROVAL`, không có account mới.
- Reject → không có account; request `REJECTED`; không thể approve lại (409).
- Maker hủy request pending → `CANCELLED`; cùng idempotency key replay kết quả cũ và chỉ có một audit event `REQUEST_CANCELLED`.
- Người không phải maker không hủy được request; request terminal không thể bị hủy (403/409).
- Maker-checker violation → không đổi trạng thái request.
- Branch mismatch → 403, không lộ request của branch khác (404/403).
- Audit append-only: UPDATE/DELETE `account_opening_audit` bị trigger chặn.
- Existing tests `POST /v1/accounts` vẫn pass, không thay đổi contract.

### 10.3 Security tests

- Token thiếu audience `account-service` → 401.
- Token user thường gọi endpoint staff → 403.
- Token teller gọi approve → 403 (trừ khi có cả grant approve).
- Không có wildcard/claim fallback: thêm claim `account-opening:approve` trong JWT không có Identity grant → vẫn 403.
- Không log token/secret; correlation ID có trong audit.
- List/get trả masked account number; không trả dữ liệu branch khác.
- `BANK_TELLER` draft role cũ không tự động có hiệu lực; chỉ role version PUBLISHED + assignment ACTIVE mới resolve grant.

### 10.4 E2E / contract

- Internet banking self-open: customer tạo tài khoản, list thấy tài khoản mới.
- Teller tạo request → manager approve → account xuất hiện trong list của khách; khách thấy đúng masked number/status.
- Teller tạo request → manager reject → không có tài khoản; teller/manager xem được trạng thái REJECTED.
- Teller maker hủy request pending → trạng thái `CANCELLED` hiển thị trong workspace.
- Các luồng frontend/API contract có kiểm thử riêng; live E2E vẫn cần runtime và cấu hình môi trường, theo dõi tại [`plan-jan.md`](../../plans/active/plan-jan-2027-01.md).

---

## 11. Kế hoạch triển khai theo bước (Implementation Checklist)

> **Trạng thái hiện tại:** Phase 1–4 đã được triển khai trong source: account-opening API, Identity/branch authorization, Teller request UI, Admin approval UI, BFF, integration tests và runbook. Các checkbox phía dưới là kế hoạch ban đầu được lưu lại, không phải danh sách việc còn thiếu. Việc rollout/live verification và các policy ngoài MVP được theo dõi tại [`plan-jan.md`](../../plans/active/plan-jan-2027-01.md).

### Phase 0 — Chốt quyết định & điều kiện tiên quyết

- [ ] Chốt tên permission: `account-opening:request` / `account-opening:approve` / `account-opening:read` (hoặc tên khác nếu team thống nhất).
- [ ] Chốt role nào được tạo/duyệt: `BANK_TELLER` (request), `BRANCH_MANAGER`/`OPERATIONS_OFFICER` (approve).
- [ ] Chốt cơ chế employee ↔ branch (Identity `BRANCH` grant; có cần employee profile riêng không).
- [ ] Chốt nguồn KYC reference (`kycReference`) và customer request reference (`customerRequestReference`); ai xác minh.
- [ ] Chốt scope Phase 1 chỉ cá nhân (INDIVIDUAL) hay mở rộng tổ chức; nếu tổ chức cần thiết kế riêng.
- [x] Customer lookup theo branch có trên Teller `/customers`; mở tài khoản liên kết Party qua lookup thay vì nhập UUID thủ công.
- [ ] Provision Keycloak clients `core-banking-teller`, `core-banking-admin` (nếu dùng UI) + audience mapper cho account/identity; xác minh trên realm.
- [ ] Chốt policy KYC/consent và thời hạn lưu request/audit.

### Phase 1 — Identity & phân quyền

- [ ] Thêm migration identity (V13+) seed permission `account-opening:*` vào `permission_catalog`.
- [ ] Tạo Role Version mới cho `BANK_TELLER`/`BRANCH_MANAGER` (không sửa version đã publish), publish đúng quy trình; không seed assignment tự động.
- [ ] Cập nhật `docs/database/AUTHORIZATION-DATA-DICTIONARY.md` và test cho permission mới.
- [ ] Xác nhận `IdentityPrincipalService` trả grant `BRANCH` cho nhân viên; viết test resolve.

### Phase 2 — Account service (backend)

- [ ] Thêm migration `V3__create_account_opening_workflow.sql` (bảng request/idempotency/audit + trigger).
- [ ] Thêm domain: `AccountOpeningRequest`, `AccountOpeningStatus`, `AccountOpeningDecision`, response DTO.
- [ ] Thêm repository `JdbcAccountOpeningRepository`:
  - `insertRequest`, `findById`, `list`, `lockForDecision` (`FOR UPDATE`), `markCompleted`, `markRejected`, `saveIdempotency`, `findIdempotency`.
- [ ] Thêm `AccountOpeningAuthorizationService`:
  - `requireRequest(jwt, branchId)` → resolve principal + grant `BRANCH`.
  - `requireRead(jwt, request)` → branch grant.
  - `requireDecision(jwt, request)` → grant approve + branch match + maker-checker.
- [ ] Thêm `AccountOpeningService`:
  - `createRequest` (validate trước tx, idempotency, audit).
  - `decide` (lock, maker-checker, APPROVE tạo account trong cùng tx, REJECT, audit, idempotency).
  - `get/list` (branch scope, masking).
- [ ] Thêm `AccountOpeningController`:
  - `POST /v1/account-opening-requests`
  - `GET /v1/account-opening-requests/{id}`
  - `GET /v1/account-opening-requests`
  - `POST /v1/account-opening-requests/{id}/decisions`
- [ ] Thêm exception handler mapping 400/403/404/409/422/503 và correlation ID.
- [ ] Giữ nguyên `AccountController.create` / `AccountService.create` cho self-service; đảm bảo test cũ pass.
- [ ] Thêm `AccountOpeningService` gọi `AccountService`/repository tạo account trong transaction (cẩn thận self-invocation `@Transactional`; dùng chung transaction hoặc gọi repository trực tiếp trong service).
- [ ] Đảm bảo không gọi HTTP Identity/Party/Branch bên trong transaction ghi (BR-016).
- [ ] Cập nhật OpenAPI/API docs (nếu api-docs proxy tự lấy springdoc thì kiểm tra).

### Phase 3 — Frontend (nếu làm UI)

- [x] Teller Portal:
  - Trang `/accounts/open` (`frontend/apps/teller-portal/src/app/accounts/open/page.tsx` + `account-opening-workspace.tsx`): form nhập `partyId`, `accountNumber`, `kycReference`, `customerRequestReference`, `note`; `branchId` lấy từ server config (`ACCOUNT_OPENING_BRANCH_ID ?? USER_PROVISIONING_BRANCH_ID`).
  - BFF route handler gọi `POST /v1/account-opening-requests` bằng token server-side, gửi `Idempotency-Key`, kiểm tra same-origin và pass-through RFC 9457 `ProblemDetail`.
  - Danh sách request của branch + trạng thái đã che số tài khoản.
- [x] Admin Portal / Branch Manager:
  - Trang `/accounts/approvals` (`frontend/apps/admin-portal/src/app/accounts/approvals/page.tsx` + `account-opening-approvals.tsx`) mặc định lọc `PENDING_APPROVAL`; nút APPROVE/REJECT với reason; gọi `POST .../decisions` qua BFF.
  - Không cho client tự quyết định quyền; server enforce.
- [x] Hiển thị lỗi rõ ràng: 403 branch/self-approval, 409 conflict, 422 party/branch invalid, 503 service unavailable.
- [x] Không log raw access token (đã xóa `console.log` token ở `internet-banking/src/lib/server-session.ts` và `console.log("session", session)` ở `teller-portal/src/app/user-provisioning/page.tsx`); thêm dev-only safe claims logger `@corebank/auth-utils/jwt-diagnostics` và auto-refresh `@corebank/auth-utils/keycloak-refresh`.

### Phase 4 — Test, audit & rollout

- [x] Unit/integration/security tests theo Mục 10 (bao gồm concurrency 2 approve cùng lúc và branch client 404/inactive/503 trong `AccountOpeningEndpointIntegrationTests.java`).
- [x] CI: `.github/workflows/ci.yml` chạy `account-service`, `identity-service`, `identity-provisioner` và frontend job (`@corebank/api-contracts`, `@corebank/auth-utils`, `internet-banking`, `admin-portal`, `teller-portal`).
- [x] Đồng bộ Keycloak clients (`core-banking-teller`, `core-banking-admin`, `account-service-branch-reader`) vào `deploy/local/keycloak/realm-core-banking.json` và nâng `deploy/local/seed-user-provisioning-staff.sh` lên `BANK_TELLER` v2 / `BRANCH_MANAGER` v2.
- [x] Hạ `spring.datasource.hikari.maximum-pool-size: 4` (`minimum-idle: 1`) trong `application-local.yml` cho toàn bộ 13 backend services có datasource.
- [x] Tài liệu vận hành (xem Mục 16).
- [ ] Rollout production: bật permission/role cho pilot branch; không chạy migration production khi chưa backup/review (`identity-service` tắt Flyway — chạy migrator thủ công; `account-service` tự chạy Flyway khi khởi động).

---

## 12. Tiêu chí chấp nhận (Acceptance Criteria)

- **AC-001**: Khách hàng tự tạo tài khoản cho mình vẫn hoạt động đúng như trước; không thể tạo cho Party khác.
- **AC-002**: Teller có grant `account-opening:request` đúng branch tạo được request `PENDING_APPROVAL`; không có tài khoản nào được tạo ở bước này.
- **AC-003**: Teller không có grant hoặc grant branch khác bị từ chối 403; không thấy request branch khác.
- **AC-004**: Approver cùng branch APPROVE được request của người khác; tài khoản được tạo đúng `partyId`, `accountNumber`, `PAYMENT`, `VND`, `ACTIVE`; request chuyển `COMPLETED`.
- **AC-005**: Approver không thể tự duyệt request do chính mình tạo (403/409).
- **AC-006**: REJECT yêu cầu reason; request `REJECTED`, không tạo tài khoản, không thể approve lại.
- **AC-007**: Hai approve đồng thời chỉ tạo đúng 1 tài khoản; request còn lại nhận 409.
- **AC-008**: Nếu tạo tài khoản lỗi (trùng số tài khoản/Party invalid/DB lỗi), toàn bộ transaction rollback; không có account mồ côi; request giữ `PENDING_APPROVAL` để retry.
- **AC-009**: Idempotency replay trả đúng response cũ; cùng key khác payload trả 409.
- **AC-010**: Mọi hành động tạo/duyệt/từ chối/hủy đều có `correlationId`, actor, branchId; audit append-only, không sửa/xóa được.
- **AC-011**: Không có đường vòng cho IT/System Admin/Platform Admin tạo hoặc duyệt tài khoản nếu không có grant nghiệp vụ.
- **AC-012**: Tất cả test hiện có của account-service/identity-service vẫn pass; test mới bao phủ toàn bộ ma trận quyền và edge cases.
- **AC-013**: Maker có thể hủy request `PENDING_APPROVAL` của chính mình; người khác và mọi request terminal đều bị từ chối; retry cùng idempotency key không tạo audit lặp.

---

## 13. Rủi ro còn lại & lưu ý

| Rủi ro | Mức độ | Giảm thiểu |
|---|---|---|
| Dùng nhầm `account:create` scope `BRANCH` → không hoạt động hoặc phá vỡ semantics | HIGH | Tạo permission mới `account-opening:*`; giữ `account:create` cho `SELF` |
| Cấp hoặc thu hồi branch grant sai phạm vi → teller thao tác sai chi nhánh | HIGH | Bắt buộc grant `BRANCH` active + validate branch-service; test negative branch |
| Gọi HTTP Party/Identity trong transaction ghi → giữ lock/rollback phức tạp | HIGH | Validate trước transaction; transaction ghi chỉ DB nội bộ |
| Self-approval/maker-checker bị bỏ qua | HIGH | Kiểm tra `decided_by != initiator` ở service + repository; test bắt buộc |
| Race condition hai approve cùng lúc | MEDIUM | `SELECT ... FOR UPDATE` + unique `account_number`; test concurrency |
| Tạo tài khoản xong nhưng request update fail | HIGH | Cùng transaction; rollback toàn bộ |
| Lộ số tài khoản/PII trong list/audit | MEDIUM | Mask list; audit không lưu full number; phân quyền branch |
| KYC/eKYC, consent và retention chưa được nối với hệ thống nghiệp vụ thật | HIGH | Chốt owner/chính sách và tích hợp trước production; không coi `kycReference` là bằng chứng xác minh |
| Keycloak, secrets và runtime live chưa được xác minh trong môi trường triển khai | HIGH | Hoàn tất preflight và cross-portal E2E trước rollout; không gửi secrets qua chat |
| Rollout production chưa được phê duyệt | HIGH | Pilot branch, backup và migration review trước khi bật role/permission |

---

## 14. Quyết định ban đầu và việc còn cần chốt

Các quyết định dưới đây đã được chốt trong MVP: dùng permission riêng `account-opening:*`; Teller tạo request và approver khác người maker quyết định; employee branch scope lấy từ Identity grant; chỉ hỗ trợ khách hàng cá nhân; đã có Teller/Admin UI và customer lookup branch-scoped. Endpoint maker-only cancel cũng đã được triển khai. Không dùng danh sách này làm blocker cho implementation hiện tại.

Các quyết định còn mở trước khi mở rộng/production:
1. Nguồn `kycReference` và `customerRequestReference`, bằng chứng cần lưu và owner xác minh.
2. Khi nào tích hợp KYC/eKYC thật, consent và chính sách retention/compliance.
3. Chính sách hiển thị đầy đủ hay luôn mask account number theo từng vai trò.
4. Thời hạn lưu request/audit/idempotency và phê duyệt rollout production.

---

## 15. File tham chiếu hiện có trong repo

- `services/account-service/src/main/java/com/banking/platform/account/web/AccountController.java`
- `services/account-service/src/main/java/com/banking/platform/account/application/AccountService.java`
- `services/account-service/src/main/java/com/banking/platform/account/application/AccountAuthorizationService.java`
- `services/account-service/src/main/resources/db/migration/V1__create_account_tables.sql`
- `services/account-service/src/main/resources/db/migration/V2__account_create_idempotency_and_audit.sql`
- `services/account-service/src/main/java/com/banking/platform/account/web/RetailSeedAccountController.java`
- `services/identity-service/src/main/resources/db/migration/V3__create_role_permission_catalog.sql`
- `services/identity-service/src/main/resources/db/migration/V4__seed_default_global_roles_and_permissions.sql`
- `services/identity-service/src/main/resources/db/migration/V11__activate_scoped_account_and_transfer_permissions.sql`
- `services/identity-service/src/main/java/com/banking/platform/identity/application/IdentityPrincipalService.java`
- `docs/database/AUTHORIZATION-DATA-DICTIONARY.md`
- `docs/api/API-CONTRACTS.md`
- `docs/reports/archive/THREE-FRONTENDS-IMPLEMENTATION-REPORT.md`
- `docs/reports/archive/SOURCE_CODE_ANALYSIS-2026-12-23.md`
- `frontend/apps/teller-portal/src/app/accounts/open/page.tsx`
- `frontend/apps/admin-portal/src/app/accounts/approvals/page.tsx`
- `deploy/local/keycloak/realm-core-banking.json`
- `deploy/local/seed-user-provisioning-staff.sh`

---

## 16. Hướng dẫn vận hành (Runbook ngắn gọn)

### 16.1 Migration & dữ liệu nền
1. **Identity DB (`identity_schema`)**: chạy Flyway `V22__seed_account_opening_permissions.sql` bằng migrator (thêm `account-opening:{request,approve,read}`, publish `BANK_TELLER` v2 `20000000-0000-4000-8000-000000000003` và `BRANCH_MANAGER` v2 `20000000-0000-4000-8000-000000000004`).
2. **Account DB (`account_schema`)**: `account-service` tự migrate workflow V3 và constraint idempotency cancel ở V5 khi khởi động.
3. **Keycloak**: realm import từ `deploy/local/keycloak/realm-core-banking.json` đã gồm `core-banking-teller` (`:3002`), `core-banking-admin` (`:3001`) với 3 audience mapper (`account-service`, `identity-service`, `identity-provisioner`), và service account `account-service-branch-reader` (audience `branch-service`, role `branch-reference-reader`).
4. **Seed staff local**: chạy `deploy/local/seed-user-provisioning-staff.sh` với `LOCAL_BRANCH_ID=<branch-uuid>` để gán `BANK_TELLER` v2 cho `teller-01` và `BRANCH_MANAGER` v2 cho `manager-01`.

### 16.2 Quy trình nghiệp vụ
- **Teller (Maker)** đăng nhập `http://localhost:3002/accounts/open`, nhập `partyId` (UUID `INDIVIDUAL`/`ACTIVE`), `accountNumber`, `kycReference`, `customerRequestReference`, bấm gửi → tạo `PENDING_APPROVAL` (chưa tạo tài khoản).
- Maker có thể hủy request đang `PENDING_APPROVAL` của chính mình từ workspace Teller; thao tác yêu cầu grant `account-opening:request` và `Idempotency-Key`, chuyển request sang `CANCELLED` và ghi audit.
- **Branch Manager (Checker)** đăng nhập `http://localhost:3001/accounts/approvals`, chọn dòng `PENDING_APPROVAL`, đối chiếu KYC rồi chọn **APPROVE** (tạo tài khoản nguyên tử + audit trong 1 TX) hoặc **REJECT** (bắt buộc nhập lý do).

### 16.3 Xử lý mã lỗi thường gặp
| HTTP / Code | Nguyên nhân | Cách xử lý |
|---|---|---|
| `401` | Access token hết hạn hoặc thiếu audience | Auth.js tự refresh bằng `refresh_token`; nếu refresh thất bại thì redirect `/login`. Kiểm tra audience mappers trên Keycloak. |
| `403 ACCOUNT_OPENING.MAKER_CHECKER_VIOLATION` | Người duyệt trùng người khởi tạo | Dùng tài khoản Branch Manager khác để duyệt. |
| `403 ACCOUNT_OPENING.REQUEST_NOT_MAKER` | Người gọi không phải maker của request | Đăng nhập đúng tài khoản tạo request; chỉ maker mới được hủy. |
| `403` (branch grant) | User thiếu grant `account-opening:*` trên `branchId` | Kiểm tra `role_assignment` v2 và `scope_id == branchId`. |
| `404 ACCOUNT_OPENING.REQUEST_NOT_FOUND` | Request không tồn tại hoặc không thuộc phạm vi truy cập | Kiểm tra request ID và quyền branch-scoped. |
| `409 ACCOUNT_OPENING.INVALID_STATE` | Request đã được duyệt, từ chối hoặc hủy | Chỉ request `PENDING_APPROVAL` mới có thể bị hủy. |
| `409 ACCOUNT_OPENING.PENDING_NUMBER_EXISTS` / `ACCOUNT.NUMBER_EXISTS` | Trùng số tài khoản đang chờ duyệt hoặc đã tồn tại | Kiểm tra danh sách hiện có, đổi số tài khoản nếu là yêu cầu mới. |
| `409` (idempotency conflict) | Cùng `Idempotency-Key` nhưng payload khác | Tải lại trạng thái yêu cầu cũ trước khi gửi lại với key mới. |
| `422 ACCOUNT_OPENING.BRANCH_NOT_ELIGIBLE` | Chi nhánh không tồn tại hoặc không `ACTIVE` | Kiểm tra `ACCOUNT_OPENING_BRANCH_ID` và `branch_schema.branch`. |
| `503 BRANCH.SERVICE_UNAVAILABLE` | `account-service` chưa bật/sai secret `branch-service` hoặc `branch-service` down | Kiểm tra `ACCOUNT_BRANCH_VALIDATION_ENABLED=true`, `ACCOUNT_BRANCH_CLIENT_SECRET`, và `:8082/actuator/health`. |
