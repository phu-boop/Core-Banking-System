# Feature Specification (IMPLEMENTED): User Provisioning — Tạo user/identity cho khách hàng & nhân viên

**Feature Branch**: `user-provisioning`  
**Created**: 2026-12-23  
**Status**: IMPLEMENTED in source; live Keycloak/service configuration and full integration verification remain environment-dependent.
**Input**: Câu hỏi “user ai được tạo?” dựa trên hiện trạng repo, thực tiễn vận hành ngân hàng và nguyên tắc IAM/maker-checker.

> **Cảnh báo phạm vi:** Các yêu cầu TO-BE và quyết định vận hành còn mở được phân biệt với phần đã triển khai. Mục 0 theo dõi trạng thái hiện tại; các mô tả ban đầu ở Mục 1–2 là bối cảnh lịch sử, không phải trạng thái code hiện nay.

---

## 0. Roadmap ưu tiên P0 (checklist theo dõi)

> Cập nhật: 2027-01-02. `[x]` = đã có code; phụ thuộc runtime/Keycloak được ghi riêng, không được hiểu là live E2E đã pass.

- [x] **P0-1 — Resolve grant theo role assignment**
  - `JdbcUserProvisioningRepository.hasGrant` kiểm tra cả `authorization_grant` trực tiếp và grant suy ra từ `role_assignment` → `role_version` (PUBLISHED) → `role_catalog`/`permission_catalog` ACTIVE; yêu cầu `user_identity.status = 'ACTIVE'`, assignment `ACTIVE`, trong thời hạn hiệu lực, `revoked_at IS NULL` (khớp logic `JdbcIdentityMappingRepository.FIND_GRANTS_SQL`).
  - Có test cho role-derived grant hợp lệ và assignment hết hạn bị từ chối.
- [x] **P0-2 — Cấu hình OAuth2/Keycloak admin client cho user-provisioning**
  - `UserProvisioningClientConfiguration` tạo `OAuth2AuthorizedClientManager` + `RestClient` riêng cho Keycloak/Party/Branch, dùng registration nội bộ và `@Qualifier` để không xung đột bean với `RetailSeedClientConfiguration`.
  - `OidcUserProvisioningKeycloakClient` dùng đúng manager/rest client được qualify; `application.yml` bind `provisioner.user-provisioning.*`; `UserProvisioningService` dùng `ProvisionerSecurityProperties.cliClientId()` thay vì hardcode.
  - Còn phụ thuộc vận hành: tạo Keycloak service client `user-provisioning-*` + secret trong `.env` ngoài repo.
- [x] **P0-3 — Thay stub Party client bằng client thật + validate Party/Branch**
  - `OidcUserProvisioningPartyClient`: `POST /v1/customers` tạo `NEW_CUSTOMER` (kèm `managingBranchId`, idempotency theo `requestId`), `GET /internal/v1/parties/{partyId}/reference` validate `ACTIVE` + `INDIVIDUAL`.
  - `OidcUserProvisioningBranchClient`: gọi `GET /internal/v1/branches/{branchId}/reference` (branch-service bổ sung endpoint + client role `branch-reference-reader`) để validate branch tồn tại/`ACTIVE`.
  - Stub giữ làm fallback fail-closed → `503` khi chưa cấu hình; lỗi/không gọi được service → `503`.
  - Còn phụ thuộc vận hành: tạo/cấp Keycloak service client `user-provisioning-*` + secret ngoài repo (Party client cần audience `party-service` + role `party:create`/`party-reference-reader`; Branch client cần audience `branch-service` + role `branch-reference-reader`).
- [x] **P0-4 — Gia cố saga/transaction/retry/idempotency**
  - Các HTTP outbound của Party/Keycloak được thực hiện ngoài transaction ngắn ghi trạng thái; request được khóa khi apply/activate và thao tác dùng idempotency reservation để chống apply trùng.
  - Correlation ID được truyền xuyên BFF/service và gắn audit.
    - **Đã xác minh 2027-01-02:** toàn bộ 24 test trong `UserProvisioningEndpointIntegrationTests` pass.
    - Root cause trước đó: thiếu `UPDATE` trên `identity_schema.user_provisioning_idempotency_record`; migration `V28__grant_user_provisioning_idempotency_update.sql` đã bổ sung grant least-privilege cho provisioner.

---

## 1. Mục tiêu & bối cảnh

### 1.1 Bối cảnh trước triển khai (historical)

Các quan sát dưới đây mô tả trạng thái ban đầu khi viết spec ngày 2026-12-23; không đại diện cho trạng thái hiện tại.

Trong `Core-Banking-System` hiện nay:

- **Không có API tạo user/identity** cho khách hàng hay nhân viên.
- `identity-service` là service **read-only**: chỉ resolve principal, đọc mapping, đọc grant/role assignment và directory; không có API tạo/sửa/disable `user_identity`, Role Assignment hay grant.
- `identity-provisioner` hiện chỉ hỗ trợ hai hành động:
  - `ASSIGN_ROLE`
  - `REVOKE_ASSIGNMENT`
- Operator/approver của `identity-provisioner` **không tạo được user mới**: target user phải tồn tại và `ACTIVE` trong `identity_schema.user_identity` trước khi submit request (`TARGET_NOT_ACTIVE` nếu chưa có).
- Keycloak là nơi quản lý user đăng nhập/password/token. Realm local `deploy/local/keycloak/realm-core-banking.json` **không seed user nào** (`users: []`).
- Luồng tạo user duy nhất hiện có trong source là **Retail Seed local-only**, chỉ tạo cố định một user demo `demo-customer-01` / `DEMO-CUST-001`, không dùng cho khách hàng thật.
- Chưa có:
  - Quy trình nghiệp vụ tạo user cho khách hàng (self-registration/eKYC hoặc teller/RM hỗ trợ).
  - Maker-checker cho việc tạo/duyệt user.
  - Cơ chế employee ↔ branch cho nhân viên khởi tạo yêu cầu.
  - Bảng lưu request/approval/step/audit cho user provisioning.
  - Cách cấp phát và đồng bộ Keycloak user ↔ `user_identity` ↔ Party một cách có kiểm soát ngoài seed local.
  - UI/API cho Admin Portal `/users` (đã được triển khai sau mốc đánh giá ban đầu).

### 1.2 Phân biệt thuật ngữ

| Thuật ngữ | Ý nghĩa trong repo | Ví dụ |
|---|---|---|
| **User / Identity** | Tài khoản đăng nhập (Keycloak user) + mapping `(issuer, subject)` → `user_id` trong `identity_schema.user_identity` | `demo-customer-01`, `user_id`, `party_id` |
| **Party / Customer** | Hồ sơ khách hàng (cá nhân/tổ chức) trong `party_schema.party` | `DEMO-CUST-001` |
| **Account** | Tài khoản ngân hàng trong `account_schema.account` | `DEMO-ACC-CUST-001` |
| **Grant / Role Assignment** | Quyền được cấp cho user (trực tiếp hoặc qua Role Version + scope `SELF`/`ACCOUNT`/`BRANCH`) | `account:read SELF`, `RETAIL_CUSTOMER` |

> Tạo **Party** (`POST /v1/customers`) không phải tạo user. Tạo **Account** (`POST /v1/accounts` hoặc luồng account-opening) không phải tạo user. Tài liệu này chỉ giải quyết **user/identity**.

### 1.3 Thực tiễn ngân hàng & nguyên tắc tham khảo

Theo thực tiễn vận hành ngân hàng và quản trị danh tính:

- **Khách hàng cá nhân** có thể tự đăng ký/tạo user cho **chính mình** qua kênh số/eKYC, sau khi xác minh danh tính theo quy định.
- **Giao dịch viên / RM** được **tiếp nhận, đối chiếu giấy tờ, khởi tạo yêu cầu** tạo user cho khách trong phạm vi chi nhánh; **không tự ý tạo user hoàn chỉnh** nếu chưa qua KYC và cấp phê duyệt.
- **Cấp phê duyệt (trưởng phòng/chi nhánh/operations)** phê duyệt/từ chối theo nguyên tắc **maker-checker (4 mắt)**: người khởi tạo ≠ người phê duyệt.
- **IAM operator/back-office** thực hiện bước kỹ thuật (tạo Keycloak user, mapping, role assignment) sau khi request được duyệt; không tự ý tạo user ngoài request.
- **Nhân viên IT / system admin / platform admin** không được tạo user nghiệp vụ cho khách nếu không có quy trình đặc biệt, phê duyệt và audit.
- **Người thứ ba/khách hàng khác** không được tạo user thay khách nếu không phải người đại diện/giám hộ hợp pháp hoặc có ủy quyền hợp lệ.
- **Không dùng chung user**, không gửi mật khẩu/token qua API/audit/log; user mới phải ở trạng thái disabled cho đến khi kích hoạt và bắt đổi mật khẩu.
- Tại Việt Nam, **Thông tư 17/2024/TT-NHNN** (hiệu lực từ 01/7/2024, thay thế Thông tư 23/2014/TT-NHNN) quy định điều kiện, hồ sơ, thủ tục mở tài khoản thanh toán; cá nhân từ đủ 15 tuổi có thể mở tài khoản, người chưa đủ 15 tuổi/hạn chế năng lực hành vi dân sự mở qua người đại diện/giám hộ; tổ chức mở qua người đại diện hợp pháp.

> **Lưu ý pháp lý:** Tài liệu chỉ tóm tắt từ nguồn tra cứu, không phải tư vấn pháp lý. Khi triển khai production cần đối chiếu bản gốc Thông tư 17/2024/TT-NHNN, Thông tư 23/2014/TT-NHNN (được sửa đổi) và quy định nội bộ từng ngân hàng.

Nguồn tham khảo:
- [Thông tư 17/2024/TT-NHNN — điều kiện mở tài khoản (MB)](https://www.mbbank.com.vn/tin-tuc/blog/tai-khoan-thanh-toan-la-gi)
- [Thủ tục mở tài khoản thanh toán — Thư Viện Pháp Luật](https://thuvienphapluat.vn/chinh-sach-phap-luat-moi/vn/ho-tro-phap-luat/tu-van-phap-luat/43679/thu-tuc-mo-tai-khoan-thanh-toan-tai-ngan-hang?rel=tin_tuc_chitietvb)
- [Thông tư 23/2014/TT-NHNN — Luật Việt Nam](https://luatvietnam.vn/tai-chinh/thong-tu-23-2014-tt-nhnn-ngan-hang-nha-nuoc-viet-nam-88932-d1.html)
- [NHNN tăng cường an toàn mở/sử dụng tài khoản thanh toán](https://tapchinganhang.gov.vn/ngan-hang-nha-nuoc-viet-nam-tang-cuong-cac-bien-phap-dam-bao-an-toan-trong-mo-va-su-dung-tai-khoan-thanh-toan-9385.html)
- [FINCEN — yêu cầu xác minh danh tính khi mở tài khoản](https://www.fincen.gov/system/files/federal_register_notice/section326banks.pdf)

---

## 2. Baseline source ban đầu (historical, 2026-12-23)

Các bảng dưới đây mô tả source trước khi user-provisioning được triển khai. Không dùng chúng để suy ra trạng thái hiện tại; xem Mục 0 và Mục 3–9.

### 2.1 Thành phần & bằng chứng

| Thành phần | Hiện trạng | Bằng chứng |
|---|---|---|
| `identity-service` | Read-only API: `GET /v1/identity/me`, `GET /v1/identity/users`, `POST /internal/v1/principals:resolve`, `GET /internal/v1/principals/{userId}`; không có API tạo/sửa/disable mapping | `services/identity-service/src/main/java/com/banking/platform/identity/web/IdentityPrincipalController.java`; `services/identity-service/README.md` |
| DB role runtime | `identity_service_app` chỉ có `SELECT` trên `user_identity`, `authorization_grant`, catalog/assignment; không ghi được | `V1__create_identity_mapping_and_grants.sql`; `V6__grant_provisioner_identity_and_assignment_access.sql`; `services/identity-service/README.md` |
| `identity-provisioner` | Chỉ `ASSIGN_ROLE` và `REVOKE_ASSIGNMENT`; scope `SELF`/`ACCOUNT`/`BRANCH`; target phải tồn tại và `ACTIVE` | `ProvisioningService.SUPPORTED_ACTIONS`, `validate()`; `ProvisioningController`; `services/identity-provisioner/README.md` |
| Provisioning auth | `@PreAuthorize('operator')` cho dry-run/submit/apply; `@PreAuthorize('approver')` cho approve; đọc request cho cả hai; token phải có audience `identity-provisioner` và role trong `resource_access.identity-provisioner-cli.roles`; caller phải có active Identity mapping | `ProvisioningController`; `ProvisionerSecurityConfiguration`; `JdbcProvisioningRepository.findActiveOperator` |
| Maker-checker hiện có | Approver phải khác requester (`SEPARATION_OF_DUTIES`); approver không được apply request do chính mình duyệt (`SEPARATION_OF_DUTIES`); approval gắn `payloadHash` | `ProvisioningService.approve`, `ProvisioningService.apply` |
| Keycloak realm | Realm local có client `identity-provisioner-cli` với client roles `operator`, `approver`; `core-banking-web` có `user-directory-reader`; **không có user nào được seed** | `deploy/local/keycloak/realm-core-banking.json` |
| Retail Seed | Local-only, bật bởi `provisioner.retail-seed.enabled=true` + `SEED_TARGET_ENVIRONMENT=local`; chỉ tạo cố định `demo-customer-01`/`DEMO-CUST-001`; user tạo disabled, có `UPDATE_PASSWORD`; mapping `user_identity` được insert bởi provisioner; role assignment qua ProvisioningService cần approver khác; `complete` mới enable login | `RetailSeedController`, `RetailSeedService`, `OidcKeycloakAdminClient`, `JdbcRetailSeedStore`, `V9__create_retail_seed_workflow.sql` |
| Keycloak Admin service account | `identity-provisioner-keycloak-admin` được cấp `realm-management` role `manage-users` (theo README local); chỉ dùng cho Retail Seed local | `services/identity-provisioner/README.md` |
| Tạo Party | `POST /v1/customers` yêu cầu authority `party:create`; tạo `party_schema.party`, không tạo Keycloak user hay `user_identity` | `PartyController.create`, `PartyService.create` |
| Admin Portal `/users` | Historical state at initial review; current directory and user lifecycle workflows are implemented, subject to live role/configuration | `frontend/apps/admin-portal/src/components/admin-users-workspace.tsx` |

### 2.2 Ai đang làm được gì với user?

| Actor | Tạo user/identity? | Thực tế trong repo |
|---|---|---|
| Khách hàng / retail user | **Không** | Không có API đăng ký user; không có self-registration/eKYC |
| Teller / RM | **Không** | Không có endpoint tạo user; role `BANK_TELLER` còn DRAFT/not assignable |
| Branch Manager | **Không** | Không có endpoint tạo/duyệt user |
| `identity-provisioner-cli:operator` | **Không tạo user trực tiếp** | Chỉ dry-run/submit/apply `ASSIGN_ROLE`/`REVOKE_ASSIGNMENT`; target user phải có sẵn |
| `identity-provisioner-cli:approver` | **Không** | Chỉ approve request do người khác tạo; không tạo user |
| Operator + Approver (2 người) | **Không tạo user**, chỉ gán/thu hồi role | `ProvisioningService` chỉ hỗ trợ 2 action; có maker-checker |
| `identity-service` runtime | **Không** | Read-only DB role + read-only API |
| Platform/Admin qua API nghiệp vụ | **Không** | Không có API tạo user |
| Keycloak realm admin / bootstrap ngoài ứng dụng | **Có — ngoài luồng ứng dụng** | Tạo user trong Keycloak; cần insert `user_identity` bằng migrator/quy trình privileged (repo không tự động hóa) |
| Retail Seed local-only | **Có — chỉ user demo cố định** | Caller cần client role `operator` + active mapping; tạo `demo-customer-01` disabled, mapping, Party, Account, role request; `complete` mới enable login |

### 2.3 Khoảng trống tại baseline ban đầu (historical)

1. Không có API/quy trình tạo user cho khách hàng thật.
2. Không có self-registration/eKYC; không có teller/RM khởi tạo yêu cầu tạo user.
3. Không có maker-checker cho việc tạo/duyệt/kích hoạt user.
4. Không có employee-to-branch binding cho nhân viên khởi tạo/duyệt.
5. Không có bảng request/approval/step/audit cho user provisioning.
6. Không có cơ chế đồng bộ saga giữa Keycloak user, Party và `user_identity` (chỉ seed local có workflow cố định).
7. Không có cơ chế invitation/activation an toàn (OTP/email/ID verification) và chính sách password/MFA.
8. Không có API/UI quản trị user (list/create/disable/lock) cho Admin Portal.
9. Quyền DB `GRANT INSERT ON identity_schema.user_identity TO identity_service_provisioner` (V9) là quyền **table-wide**, dù code hiện chỉ dùng cho Retail Seed cố định; cần siết lại khi mở rộng user provisioning.
10. Keycloak realm JSON không seed user/role assignment cho operator/approver; việc gán role phải làm ngoài luồng (realm admin), chưa có quy trình kiểm soát trong repo.

---

## 3. Phạm vi (Scope)

### 3.1 In scope — Phase 1 (implemented)

- **Staff-assisted user onboarding** cho khách hàng cá nhân:
  - Teller/RM có grant `user-provisioning:request` scope `BRANCH` được tạo **yêu cầu tạo user** cho khách trong chi nhánh.
  - Branch Manager/Ops có grant `user-provisioning:approve` scope `BRANCH` được **APPROVE/REJECT** yêu cầu; không được tự duyệt request của mình.
  - IAM Operator có client role `operator` (và active Identity mapping) được **apply** request đã approve để tạo Keycloak user disabled + Party (nếu new customer) + `user_identity` mapping + role assignment ban đầu (nếu request có chỉ định).
  - IAM Operator được **activate** user sau khi xác minh kích hoạt (ví dụ khách đã nhận/đổi mật khẩu tạm hoặc chi nhánh xác minh giấy tờ), với audit đầy đủ.
- Hỗ trợ 2 loại request:
  - `NEW_CUSTOMER`: tạo Party mới + Keycloak user + mapping.
  - `LINK_EXISTING_PARTY`: gắn user mới vào Party đã tồn tại (ví dụ khách đã có hồ sơ nhưng chưa có user đăng nhập).
- UI workflow hiện có: Teller tạo request; Admin xem/approve/reject/apply/activate theo quyền.
- Kiểm tra KYC/consent reference, idempotency, state machine, audit append-only, correlation ID.
- Tách nhiệm vụ: requester ≠ approver; approver ≠ applier; không có bypass cho admin/IT nếu thiếu grant/quy trình.
- Giữ nguyên `POST /v1/accounts` và luồng account-opening; tạo account là feature riêng.
- Giữ nguyên hành vi `ProvisioningService` hiện tại cho `ASSIGN_ROLE`/`REVOKE_ASSIGNMENT`.

### 3.2 Out of scope — Phase 1

- **Self-registration/eKYC** cho khách tự tạo user (đưa sang Phase 2; cần tích hợp eKYC/OTP/consent và rate limiting).
- Tạo user cho **tổ chức/doanh nghiệp**, người chưa đủ 15 tuổi, người giám hộ/đại diện pháp lý (cần mô hình Party/Corporate/guardian riêng).
- Quản lý credential/MFA/password reset/SSO/federation trong repo (Keycloak đảm nhiệm; chỉ cấu hình `UPDATE_PASSWORD` và trạng thái enabled/disabled).
- Xóa user, merge user, chuyển mapping sang Party khác, thay đổi email/username sau khi tạo.
- Tạo tài khoản ngân hàng/ledger/tiền mặt/thẻ.
- Cấp phát Keycloak client/role tự động; cấu hình realm production nằm ngoài code.
- Cấp phát production secret; không lưu credential trong source/audit/response.

### 3.3 Phase 2 (đề xuất sau)

- Self-registration/eKYC cho khách cá nhân tự tạo user cho chính mình.
- Invitation/activation qua email/SMS/OTP có token một lần.
- User disable/lock/unlock, đổi email/username theo quy trình có duyệt.
- Tích hợp HR/IAM cho tài khoản nhân viên nội bộ (staff user) và đồng bộ employee ↔ branch.
- Mở rộng Admin Portal `/users` beyond directory, user lifecycle và provisioning workflow hiện có (nếu có thêm yêu cầu cụ thể).

---

## 4. Vai trò & ma trận phân quyền (IMPLEMENTED BASELINE)

### 4.1 Danh sách actor

| Actor | Mô tả | Có được tạo user? | Ghi chú |
|---|---|---|---|
| **Retail Customer** | Khách hàng cá nhân có user/Party | **Không ở Phase 1** (Phase 2: tự đăng ký cho chính mình) | Không tạo user cho người khác; không tạo trực tiếp nếu chưa eKYC |
| **Teller / RM (Initiator)** | Nhân viên chi nhánh có active Identity mapping + grant `user-provisioning:request` scope `BRANCH` | **Không tạo trực tiếp**; được **tạo yêu cầu** cho khách trong branch | Không tự duyệt; không có quyền apply/activate |
| **Branch Approver / Manager / Ops** | Nhân viên có active Identity mapping + grant `user-provisioning:approve` scope `BRANCH` | **Không tạo trực tiếp**; được **APPROVE/REJECT** request thuộc branch | `approver != requester`; không apply request do chính mình duyệt |
| **Branch Read/Auditor** | Có grant `user-provisioning:read` scope `BRANCH` | **Không** | Chỉ xem request/trạng thái trong branch; dữ liệu PII được mask |
| **IAM Operator** | Caller có client role `operator` trên `identity-provisioner-cli` + active Identity mapping | **Có — chỉ qua apply/activate request đã approve** | Không tạo user tùy ý ngoài request; `operator != requester` và `operator != approver` |
| **IAM Approver (role assignment)** | Client role `approver` hiện có | **Không tạo user** | Chỉ approve `ASSIGN_ROLE`/`REVOKE_ASSIGNMENT` theo luồng hiện tại |
| **IT / System Admin / Platform Admin** | Quản trị kỹ thuật/hạ tầng | **Không có đường nghiệp vụ** | Không có wildcard; nếu can thiệp Keycloak/DB phải theo break-glass có phê duyệt + audit riêng |
| **Keycloak realm admin** | Quản trị Keycloak ngoài ứng dụng | **Có — bootstrap/break-glass ngoài luồng** | Không dùng cho onboarding thường ngày; phải có ticket/audit |
| **Khách hàng khác / người thứ ba** | Không phải chủ Party, không phải đại diện/giám hộ hợp pháp | **Không** | 403/404 |
| **Service client nội bộ** | Keycloak Admin service account của provisioner | **Chỉ thực thi kỹ thuật theo request đã duyệt** | Không expose ra ngoài; secret chỉ trong secret store/env |
| **Người chưa xác thực / token sai audience** | Không có JWT hợp lệ | **Không** | 401/403 |

### 4.2 Ma trận quyền được áp dụng

| Hành động | Permission / role | Scope bắt buộc | Ghi chú |
|---|---|---|---|
| Tạo yêu cầu tạo user (teller/RM) | `user-provisioning:request` | `BRANCH`, `scopeId = branchId` | Request body phải có `branchId`; phải khớp grant |
| Xem request/list | `user-provisioning:read` hoặc `request`/`approve` | `BRANCH` | Chỉ thấy request thuộc branch được cấp |
| Phê duyệt/từ chối yêu cầu | `user-provisioning:approve` | `BRANCH` | Phải cùng branch với request; `actor != initiator` |
| Apply tạo Keycloak user/Party/mapping | `operator` (client role hiện có) + active mapping | Audience `identity-provisioner` | Chỉ request đã `APPROVED`; `operator != requester/approver` |
| Activate/enable login | `operator` + active mapping | Audience `identity-provisioner` | Chỉ request đã apply xong; có `activationReference` |
| Gán role ban đầu | Nội bộ trong apply hoặc request `ASSIGN_ROLE` riêng | `SELF`/`ACCOUNT`/`BRANCH` theo role version | Nếu gộp vào request, approval của request bao phủ; nếu tách, dùng maker-checker hiện có |
| Dry-run/submit/apply role assignment hiện có | `operator` | — | Giữ nguyên hành vi hiện tại |
| Approve role assignment hiện có | `approver` | — | Giữ nguyên; `approver != requester`; approver không apply request của mình |
| Xem audit | `audit:read` (audit-service) hoặc `user-provisioning:read` | `BRANCH` | Không expose audit/PII cho khách |
| Self-registration (Phase 2) | eKYC/OTP flow + rate limit | — | Chưa triển khai Phase 1 |

### 4.3 Quy tắc phân quyền bắt buộc

- **REQ-AUTH-001**: Mọi authorization nghiệp vụ phải resolve qua Identity principal (`/internal/v1/principals` hoặc `/v1/identity/me`) và grant trả về; **không** tin claim tự khai trong JWT của client.
- **REQ-AUTH-002**: Token gọi API user provisioning phải có audience `identity-provisioner`; nếu cần resolve grant từ `identity-service`, token cần thêm audience `identity-service` (dual audience) hoặc service-to-service call có kiểm soát.
- **REQ-AUTH-003**: Không tái sử dụng `account:create` hay `account-opening:*` cho user provisioning; tạo permission riêng `user-provisioning:*`.
- **REQ-AUTH-004**: Không có permission wildcard, không kế thừa ngầm; `PLATFORM_ADMIN`/IT không có quyền nghiệp vụ mặc định.
- **REQ-AUTH-005**: `BRANCH` scope phải được cấp qua Identity (Role Assignment active) và khớp `branchId` của request; không cho phép nhân viên thao tác ngoài branch dù biết ID branch khác.
- **REQ-AUTH-006**: Teller/approver/operator phải có Identity mapping `ACTIVE`; nếu Identity không resolve được → deny/503, không fallback sang claim hay cho qua.
- **REQ-AUTH-007**: `operator` client role và Identity permission là hai lớp khác nhau: client role cho phép gọi API kỹ thuật; Identity grant xác định phạm vi nghiệp vụ branch. Cả hai phải thỏa mãn.
- **REQ-AUTH-008**: Mọi request/decision/apply/activate phải ghi audit với actor, branch, correlation ID; audit append-only, không sửa/xóa.

---

## 5. Quy tắc nghiệp vụ (Business Rules)

- **BR-001**: Không có API tạo user trực tiếp cho caller. User chỉ được tạo qua chuỗi:
  1. Tạo request (`PENDING_APPROVAL`) bởi actor có `user-provisioning:request` đúng branch, **hoặc** (Phase 2) self-registration/eKYC hợp lệ.
  2. Approve bởi actor khác có `user-provisioning:approve` cùng branch (`APPROVED`).
  3. Apply bởi IAM operator (`operator` role) khác requester/approver → tạo Keycloak user disabled + Party (nếu cần) + `user_identity` mapping + role assignment ban đầu (nếu có).
  4. Activate bởi IAM operator sau khi xác minh kích hoạt → enable Keycloak login; vẫn yêu cầu `UPDATE_PASSWORD`.
- **BR-002**: `requestType` chỉ nhận `NEW_CUSTOMER` hoặc `LINK_EXISTING_PARTY` ở Phase 1.
  - `NEW_CUSTOMER`: request phải có thông tin Party tối thiểu hợp lệ (`partyType=INDIVIDUAL`, `displayName`, `individualProfile` theo Party API); hệ thống tạo Party qua Party service với idempotency.
  - `LINK_EXISTING_PARTY`: request phải có `partyId`; Party phải tồn tại, `ACTIVE`, `INDIVIDUAL`; không tạo Party mới.
- **BR-003**: Request phải có `branchId`, `kycReference`, `customerRequestReference`, `username`, `email`, `reason`/`ticketReference` (theo policy). Không chấp nhận request thiếu KYC/consent reference.
- **BR-004**: `branchId` của request phải khớp grant `BRANCH` của người tạo và người duyệt. `operator` apply/activate không cần branch grant nhưng phải là người khác requester/approver.
- **BR-005**: **Maker-checker**: `initiator_user_id` (hoặc actor subject) phải khác `decided_by_user_id`; nếu trùng → 403/409. Đề xuất thêm: `operator.userId` khi apply/activate phải khác cả `initiator_user_id` và `decided_by_user_id` (3-eyes cho onboarding khách mới).
- **BR-006**: Không tạo Keycloak user/Party/mapping ở bước request/approve. Chỉ tạo ở bước apply sau khi request `APPROVED`.
- **BR-007**: Keycloak user phải được tạo ở trạng thái **disabled**, có required action `UPDATE_PASSWORD`, không trả mật khẩu tạm trong response/audit/log. Không lưu mật khẩu trong DB ứng dụng.
- **BR-008**: `user_identity` mapping phải dùng `issuer` cấu hình của realm và `subject = keycloak_user_id.toString()` (theo pattern Retail Seed hiện có). `user_id` nội bộ sinh trước ở request để idempotent; mapping chỉ insert sau khi Keycloak user được tạo thành công.
- **BR-009**: Không tạo mapping nếu đã tồn tại `(issuer, subject)` hoặc username/email đã tồn tại ở Keycloak/user_identity; trả `409 Conflict`, không ghi đè mapping cũ.
- **BR-010**: Một Party có thể có nhiều user identity (giữ `user_identity.party_id` không unique); nhưng mỗi user chỉ map tối đa một Party tại một thời điểm. Không tự động merge user/Party.
- **BR-011**: Request `NEW_CUSTOMER` phải tạo Party trước hoặc có bước bù trừ nếu tạo Keycloak user thất bại; ưu tiên tạo Party trước (idempotent theo `customerRequestReference`/`Idempotency-Key`), lưu `party_id` vào request/step; nếu Keycloak lỗi → request `PARTIAL` để retry, không tạo mapping rác.
- **BR-012**: Tất cả external call (Party/Keycloak/Identity) phải thực hiện ngoài transaction DB dài; dùng state machine + step table để retry/idempotent. Không giữ DB lock trong lúc gọi HTTP.
- **BR-013**: Apply/activate phải idempotent:
  - Cùng actor + operation + key + payload giống → replay response cũ.
  - Cùng key khác payload → `409 Conflict`.
  - Key đang xử lý → `409 In Progress`.
  - Key 1–128 ký tự, trim.
  - Request đã `COMPLETED` → trả response cũ (không tạo lại user/Party).
- **BR-014**: `REJECT` bắt buộc có `reason`; trạng thái `REJECTED` là terminal; không thể approve/apply lại.
- **BR-015**: `activate` chỉ thành công khi:
  - Request đã apply xong (Keycloak user, Party, mapping, role assignment nếu có đều đã ghi nhận).
  - Có `activationReference` (ví dụ mã xác minh/OTP/giấy tờ đã đối chiếu) và không rỗng.
  - Keycloak user đang disabled, có `UPDATE_PASSWORD`, username/email/party attribute khớp request.
  - Sau activate, Keycloak user được enable nhưng vẫn giữ `UPDATE_PASSWORD`; lần đăng nhập đầu bắt đổi mật khẩu.
- **BR-016**: Không cho phép sửa/xóa request/decision/audit/step đã ghi; audit append-only bằng trigger; step chỉ cập nhật trạng thái theo state machine.
- **BR-017**: Danh sách/chi tiết trả PII tối thiểu: username/email được mask cho role không phải owner; audit không lưu mật khẩu/token/secret; log không log PII đầy đủ.
- **BR-018**: Không tạo user theo danh sách khách hàng lập sẵn; mỗi request gắn một khách hàng/Party cụ thể, có `customerRequestReference`/KYC reference.
- **BR-019**: Role assignment ban đầu (nếu có trong request) chỉ được phép với Role Version `PUBLISHED`, Role `ACTIVE`, toàn bộ Permission `ACTIVE`; scope `SELF` phải bằng `partyId`. Nếu không chắc, tách thành request `ASSIGN_ROLE` riêng theo luồng hiện có.
- **BR-020**: Tất cả request/decision/apply/activate phải có correlation ID (`X-Correlation-Id`; lưu ý `identity-provisioner` hiện dùng `X-Correlation-ID` — cần thống nhất ở Phase 0) và ghi audit.
- **BR-021**: Không cho phép `operator`/`approver` hiện có dùng `ASSIGN_ROLE` để gán role cho user chưa active hoặc mapping chưa tồn tại; luồng mới phải kiểm tra target mapping active sau apply.
- **BR-022**: Break-glass (nếu có) phải là quy trình riêng có phê duyệt, ticket, audit, thời hạn, không dùng chung với API user provisioning; không hardcode admin.

---

## 6. API contract (IMPLEMENTED)

> Base path `/internal/v1/user-provisioning` được triển khai trong `identity-provisioner`. Controller hiện có create/list/get/role-version/decision/cancel/apply/activate; BFF ở Teller/Admin gọi từ server-side. Không expose endpoint nội bộ trực tiếp ra Internet. Các policy eKYC/production ở phần dưới vẫn là đề xuất hoặc phụ thuộc vận hành, không làm thay đổi trạng thái API.

### 6.1 Giữ nguyên endpoint hiện có

- `POST /internal/v1/provisioning/dry-runs`
- `POST /internal/v1/provisioning/requests`
- `GET /internal/v1/provisioning/requests/{requestId}`
- `POST /internal/v1/provisioning/requests/{requestId}/approve`
- `POST /internal/v1/provisioning/requests/{requestId}/apply`

Các endpoint này tiếp tục chỉ hỗ trợ `ASSIGN_ROLE`/`REVOKE_ASSIGNMENT`; không thay đổi contract hiện tại.

### 6.2 Endpoint mới

Các endpoint trong mục này đã được triển khai. Request/decision/apply/activate/cancel dùng idempotency key; correlation ID được đọc từ `X-Correlation-Id` hoặc `X-Correlation-ID` và được chuẩn hóa ở service.

#### `POST /internal/v1/user-provisioning/requests` — Tạo yêu cầu tạo user

- Authorization: JWT + Identity grant `user-provisioning:request` scope `BRANCH`, `scopeId == body.branchId`; caller có active Identity mapping.
- Header: `Idempotency-Key` (bắt buộc), `X-Correlation-Id`.
- Body (`NEW_CUSTOMER`):
```json
{
  "requestType": "NEW_CUSTOMER",
  "branchId": "uuid",
  "username": "customer.nguyen",
  "email": "customer.nguyen@example.test",
  "firstName": "Van A",
  "lastName": "Nguyen",
  "party": {
    "partyType": "INDIVIDUAL",
    "displayName": "Nguyen Van A",
    "individualProfile": {
      "firstName": "Van A",
      "lastName": "Nguyen",
      "dateOfBirth": "1990-01-01",
      "nationalIdHash": "64-hex-or-min-32-char-hash"
    }
  },
  "kycReference": "KYC-2026-000123",
  "customerRequestReference": "REQ-2026-000123",
  "initialRoleVersionId": "10000000-0000-4000-8000-000000000001",
  "note": "Khách mở user internet banking"
}
```
- Body (`LINK_EXISTING_PARTY`):
```json
{
  "requestType": "LINK_EXISTING_PARTY",
  "branchId": "uuid",
  "partyId": "uuid",
  "username": "customer.tran",
  "email": "customer.tran@example.test",
  "firstName": "Thi B",
  "lastName": "Tran",
  "kycReference": "KYC-2026-000124",
  "customerRequestReference": "REQ-2026-000124",
  "initialRoleVersionId": null,
  "note": "Cấp user đăng nhập cho hồ sơ đã có"
}
```
- Response `201 Created`:
```json
{
  "requestId": "uuid",
  "status": "PENDING_APPROVAL",
  "requestType": "NEW_CUSTOMER",
  "branchId": "uuid",
  "partyId": null,
  "targetUserId": "uuid",
  "username": "customer.nguyen",
  "email": "c***@example.test",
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
- Lỗi: `400` validation, `401` unauthenticated, `403` thiếu grant/sai branch/không có active mapping, `409` idempotency conflict/username-email-party trùng, `422` Party/KYC/Branch không hợp lệ, `503` Identity/Party/Branch unavailable.
- Không tạo Keycloak user/Party/mapping ở bước này.

#### `GET /internal/v1/user-provisioning/requests/{requestId}` — Xem chi tiết request

- Authorization: grant `user-provisioning:read` hoặc `request`/`approve` scope `BRANCH` khớp `branchId`; hoặc `operator`/`approver` client role kèm active mapping (cho IAM).
- Response `200`:
```json
{
  "requestId": "uuid",
  "status": "COMPLETED",
  "requestType": "NEW_CUSTOMER",
  "branchId": "uuid",
  "partyId": "uuid",
  "targetUserId": "uuid",
  "keycloakUserId": "uuid",
  "username": "customer.nguyen",
  "email": "c***@example.test",
  "kycReference": "KYC-2026-000123",
  "customerRequestReference": "REQ-2026-000123",
  "decision": {
    "decision": "APPROVE",
    "decidedBy": { "userId": "uuid", "actor": "issuer/subject" },
    "reason": "Hồ sơ KYC hợp lệ",
    "decidedAt": "2026-12-23T10:05:00Z"
  },
  "appliedBy": { "userId": "uuid", "actor": "issuer/subject" },
  "appliedAt": "2026-12-23T10:06:00Z",
  "activatedBy": { "userId": "uuid", "actor": "issuer/subject" },
  "activatedAt": "2026-12-23T10:10:00Z",
  "createdAt": "2026-12-23T10:00:00Z",
  "updatedAt": "2026-12-23T10:10:00Z"
}
```
- Lỗi: `404` not found/không thuộc branch scope (tránh lộ dữ liệu), `403`.

#### `GET /internal/v1/user-provisioning/requests?branchId=&status=&page=&size=` — Danh sách request

- Authorization: `user-provisioning:read` scope `BRANCH`; bắt buộc `branchId` khớp grant (hoặc chỉ trả các branch caller có grant — đề xuất bắt buộc `branchId` để rõ ràng).
- Validation: `page >= 0`, `1 <= size <= 100`; `status` thuộc enum hợp lệ.
- Response `200`: `{ "items": [...], "page": 0, "size": 20, "total": 1 }`; PII được mask.

#### `POST /internal/v1/user-provisioning/requests/{requestId}/decisions` — Phê duyệt / từ chối

- Authorization: JWT + grant `user-provisioning:approve` scope `BRANCH` khớp `branchId` của request.
- Header: `Idempotency-Key` (bắt buộc), `X-Correlation-Id`.
- Body:
```json
{
  "decision": "APPROVE",
  "reason": "Đã đối chiếu KYC và hồ sơ hợp lệ"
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
  - Kiểm tra `decided_by_user_id != initiator_user_id` (maker-checker).
  - Kiểm tra branch grant khớp request branch.
  - `REJECT`: cập nhật `REJECTED`, lưu reason, audit, complete idempotency → `200`.
  - `APPROVE`: cập nhật `APPROVED`, lưu decision/decidedBy/reason, audit, complete idempotency → `200`. **Chưa tạo user/Party/Keycloak ở bước này**.
- Lỗi: `400` invalid decision/reason, `403` self-approval/branch mismatch/missing grant, `404` not found/out of scope, `409` idempotency conflict/request không còn `PENDING_APPROVAL`, `503` dependency unavailable.

#### `POST /internal/v1/user-provisioning/requests/{requestId}/apply` — Thực thi tạo user

- Authorization: JWT + client role `operator` (audience `identity-provisioner`) + active Identity mapping; `operator.userId != initiator_user_id` và `operator.userId != decided_by_user_id` (đề xuất).
- Header: `Idempotency-Key` (bắt buộc), `X-Correlation-Id`.
- Body:
```json
{
  "payloadHash": "sha256-hex-of-request-payload"
}
```
- Hành vi:
  - Khóa request `FOR UPDATE`; chỉ chấp nhận status `APPROVED` hoặc `PARTIAL` (retry) hoặc `COMPLETED` (replay).
  - Kiểm tra `payloadHash` khớp request đã lưu (nếu có).
  - Nếu `NEW_CUSTOMER` và chưa có `party_id`: tạo Party qua Party service (idempotency theo requestId) → lưu `party_id` vào step/request.
  - Nếu `LINK_EXISTING_PARTY`: revalidate Party `ACTIVE INDIVIDUAL` trước khi tạo user.
  - Tạo Keycloak user **disabled** qua service account `manage-users`, với username/email/firstName/lastName, required action `UPDATE_PASSWORD`, attributes `partyId`, `provisioningRequestId`; không trả mật khẩu.
  - Lưu `keycloak_user_id` vào request/step; insert `identity_schema.user_identity` với `user_id = targetUserId`, `issuer = configured issuer`, `subject = keycloakUserId.toString()`, `party_id = partyId`, `status = ACTIVE` (user chưa login được vì Keycloak disabled).
  - Nếu request có `initialRoleVersionId`: tạo role assignment `SELF` scope `partyId` theo kiểm tra Role Version hợp lệ (hoặc tạo `ProvisioningService` request riêng — xem câu hỏi mở).
  - Cập nhật status `APPLIED` / `READY_TO_ACTIVATE` (hoặc `PARTIAL` nếu lỗi giữa chừng); audit từng bước.
- Response `200`:
```json
{
  "requestId": "uuid",
  "status": "READY_TO_ACTIVATE",
  "partyId": "uuid",
  "targetUserId": "uuid",
  "keycloakUserId": "uuid",
  "username": "customer.nguyen",
  "email": "c***@example.test",
  "steps": [
    { "step": "PARTY_CREATED", "status": "SUCCESS" },
    { "step": "KEYCLOAK_USER_CREATED", "status": "SUCCESS" },
    { "step": "IDENTITY_MAPPING_CREATED", "status": "SUCCESS" },
    { "step": "ROLE_ASSIGNED", "status": "SUCCESS" }
  ]
}
```
- Lỗi: `400` invalid payload, `403` missing operator/active mapping/SOD violation, `404` not found, `409` request chưa approved/payload hash mismatch/Keycloak username-email trùng/mapping trùng, `422` Party invalid, `503` Keycloak/Party/Identity unavailable. Lỗi giữa chừng → `PARTIAL`, retry cùng idempotency key an toàn.

#### `POST /internal/v1/user-provisioning/requests/{requestId}/activate` — Kích hoạt đăng nhập

- Authorization: JWT + client role `operator` + active Identity mapping; `operator.userId != initiator_user_id` và `operator.userId != decided_by_user_id` (đề xuất).
- Header: `Idempotency-Key` (bắt buộc), `X-Correlation-Id`.
- Body:
```json
{
  "activationReference": "OTP-2026-000123",
  "note": "Khách đã xác minh OTP và đổi mật khẩu tạm"
}
```
- Hành vi:
  - Khóa request; kiểm tra status `READY_TO_ACTIVATE` (hoặc `COMPLETED` replay).
  - Kiểm tra `activationReference` bắt buộc, không rỗng.
  - Verify Keycloak user disabled, có `UPDATE_PASSWORD`, username/email/partyId khớp request/mapping; verify Party `ACTIVE INDIVIDUAL`; verify `user_identity` mapping active.
  - Enable Keycloak user (`enabled=true`) nhưng giữ `UPDATE_PASSWORD`; cập nhật status `COMPLETED`, lưu `activated_by/at`, audit.
- Response `200`:
```json
{
  "requestId": "uuid",
  "status": "COMPLETED",
  "keycloakUserId": "uuid",
  "activatedBy": { "userId": "uuid", "actor": "issuer/subject" },
  "activatedAt": "2026-12-23T10:10:00Z"
}
```
- Lỗi: `400` thiếu activationReference, `403` SOD/role, `409` request chưa apply/không đúng trạng thái/Keycloak user mismatch, `422` Party/mapping invalid, `503` Keycloak unavailable.

#### `POST /internal/v1/user-provisioning/requests/{requestId}/cancel`

- Đã triển khai: chỉ người tạo request có grant `user-provisioning:request` được hủy khi đang `PENDING_APPROVAL`; thao tác khóa request, chuyển `CANCELLED`, ghi audit và hỗ trợ idempotent retry.

### 6.3 Enum trạng thái request

| Status | Ý nghĩa | Terminal? |
|---|---|---|
| `PENDING_APPROVAL` | Đã tạo, chờ người duyệt | Không |
| `APPROVED` | Đã duyệt, chờ IAM operator apply | Không |
| `PARTIAL` | Apply lỗi giữa chừng, có thể retry idempotent | Không |
| `READY_TO_ACTIVATE` | Đã tạo Keycloak user disabled + Party + mapping (+ role) | Không |
| `COMPLETED` | Đã activate, user có thể login và bắt đổi mật khẩu | Có |
| `REJECTED` | Bị từ chối, có reason | Có |
| `CANCELLED` | Người tạo hủy request trước khi được quyết định | Có |

### 6.4 Idempotency & error model

- Header `Idempotency-Key` bắt buộc cho `POST` tạo request, decision, cancel, apply, activate.
- Lưu `(actor, operation, key, payload_hash, response_body, created_at)`; operation là `USER_PROVISIONING_REQUEST`, `USER_PROVISIONING_DECISION`, `USER_PROVISIONING_APPLY`, `USER_PROVISIONING_ACTIVATE`.
- Response lỗi chuẩn (theo `ProvisioningExceptionHandler` hiện có):
```json
{
  "error": "User provisioning request is not approved",
  "code": "REQUEST_NOT_APPROVED",
  "correlationId": "uuid"
}
```
- Không trả stack trace/chi tiết nội bộ/secret/PII đầy đủ.

---

## 7. Thiết kế dữ liệu ban đầu (historical proposal)

DDL dưới đây là bản phác thảo lúc thiết kế, không phải schema hiện hành và không nên dùng để tạo database. Source migrations và repository hiện tại là nguồn chuẩn cho schema; các luồng P0 đã được triển khai, nhưng dữ liệu/runtime phải được xác minh riêng.

### 7.1 DDL phác thảo ban đầu (không áp dụng trực tiếp)

> Giữ lại để ghi lại quyết định thiết kế; tên migration và chi tiết schema trong ví dụ không còn là kế hoạch triển khai hiện tại.

```sql
CREATE TABLE identity_schema.user_provisioning_request (
    request_id UUID PRIMARY KEY,
    request_type VARCHAR(32) NOT NULL CHECK (
        request_type IN ('NEW_CUSTOMER', 'LINK_EXISTING_PARTY')
    ),
    status VARCHAR(32) NOT NULL CHECK (
        status IN ('PENDING_APPROVAL', 'APPROVED', 'PARTIAL',
                   'READY_TO_ACTIVATE', 'COMPLETED', 'REJECTED', 'CANCELLED')
    ),
    branch_id UUID NOT NULL,
    party_id UUID,
    target_user_id UUID NOT NULL UNIQUE,
    keycloak_user_id UUID UNIQUE,
    username VARCHAR(255) NOT NULL CHECK (length(username) > 0),
    email VARCHAR(320) NOT NULL CHECK (length(email) > 0),
    first_name VARCHAR(255),
    last_name VARCHAR(255),
    kyc_reference VARCHAR(128) NOT NULL CHECK (length(kyc_reference) > 0),
    customer_request_reference VARCHAR(128) NOT NULL
        CHECK (length(customer_request_reference) > 0),
    initial_role_version_id UUID,
    note VARCHAR(500),
    initiator_user_id UUID NOT NULL,
    initiator_actor TEXT NOT NULL CHECK (length(initiator_actor) > 0),
    decided_by_user_id UUID,
    decided_by_actor TEXT,
    decision VARCHAR(16) CHECK (decision IS NULL OR decision IN ('APPROVE', 'REJECT')),
    decision_reason VARCHAR(500),
    decided_at TIMESTAMPTZ,
    applied_by_user_id UUID,
    applied_by_actor TEXT,
    applied_at TIMESTAMPTZ,
    activated_by_user_id UUID,
    activated_by_actor TEXT,
    activated_at TIMESTAMPTZ,
    activation_reference VARCHAR(128),
    payload_hash CHAR(64) NOT NULL CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    correlation_id TEXT NOT NULL CHECK (length(correlation_id) > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT user_provisioning_decision_pair CHECK (
        (status = 'PENDING_APPROVAL' AND decision IS NULL)
        OR (status = 'APPROVED' AND decision = 'APPROVE' AND decided_by_user_id IS NOT NULL)
        OR (status = 'PARTIAL' AND decision = 'APPROVE' AND decided_by_user_id IS NOT NULL)
        OR (status = 'READY_TO_ACTIVATE' AND decision = 'APPROVE'
            AND decided_by_user_id IS NOT NULL AND party_id IS NOT NULL
            AND keycloak_user_id IS NOT NULL)
        OR (status = 'COMPLETED' AND decision = 'APPROVE'
            AND decided_by_user_id IS NOT NULL AND party_id IS NOT NULL
            AND keycloak_user_id IS NOT NULL AND activated_by_user_id IS NOT NULL)
        OR (status = 'REJECTED' AND decision = 'REJECT' AND decided_by_user_id IS NOT NULL)
        OR (status = 'CANCELLED')
    ),
    CONSTRAINT user_provisioning_new_customer_party CHECK (
        request_type = 'NEW_CUSTOMER' OR party_id IS NOT NULL
    )
);

CREATE INDEX user_provisioning_request_branch_status_idx
    ON identity_schema.user_provisioning_request (branch_id, status, created_at);
CREATE INDEX user_provisioning_request_party_idx
    ON identity_schema.user_provisioning_request (party_id, created_at);
CREATE INDEX user_provisioning_request_username_idx
    ON identity_schema.user_provisioning_request (lower(username));
CREATE INDEX user_provisioning_request_email_idx
    ON identity_schema.user_provisioning_request (lower(email));

CREATE TABLE identity_schema.user_provisioning_idempotency_record (
    actor TEXT NOT NULL CHECK (length(actor) > 0),
    operation VARCHAR(48) NOT NULL CHECK (operation IN (
        'USER_PROVISIONING_REQUEST', 'USER_PROVISIONING_DECISION',
        'USER_PROVISIONING_APPLY', 'USER_PROVISIONING_ACTIVATE'
    )),
    idempotency_key TEXT NOT NULL CHECK (length(idempotency_key) BETWEEN 1 AND 128),
    payload_hash CHAR(64) NOT NULL CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    response_body JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (actor, operation, idempotency_key)
);

CREATE TABLE identity_schema.user_provisioning_step (
    step_id UUID PRIMARY KEY,
    request_id UUID NOT NULL
        REFERENCES identity_schema.user_provisioning_request (request_id)
        ON DELETE RESTRICT,
    step_name VARCHAR(48) NOT NULL CHECK (step_name IN (
        'PARTY_CREATED', 'KEYCLOAK_USER_CREATED', 'IDENTITY_MAPPING_CREATED',
        'ROLE_ASSIGNED', 'USER_ACTIVATED'
    )),
    step_status VARCHAR(16) NOT NULL CHECK (step_status IN (
        'PENDING', 'SUCCESS', 'FAILED', 'SKIPPED'
    )),
    external_id TEXT,
    error_code VARCHAR(80),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (request_id, step_name)
);

CREATE TABLE identity_schema.user_provisioning_audit (
    audit_id UUID PRIMARY KEY,
    request_id UUID NOT NULL
        REFERENCES identity_schema.user_provisioning_request (request_id)
        ON DELETE RESTRICT,
    party_id UUID,
    branch_id UUID NOT NULL,
    actor TEXT NOT NULL CHECK (length(actor) > 0),
    actor_user_id UUID,
    action VARCHAR(48) NOT NULL CHECK (action IN (
        'REQUEST_CREATED', 'REQUEST_APPROVED', 'REQUEST_REJECTED',
        'REQUEST_APPLIED', 'REQUEST_ACTIVATED', 'REQUEST_FAILED'
    )),
    result VARCHAR(16) NOT NULL CHECK (result IN ('SUCCESS', 'DENIED', 'FAILED')),
    correlation_id TEXT NOT NULL CHECK (length(correlation_id) > 0),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX user_provisioning_audit_request_idx
    ON identity_schema.user_provisioning_audit (request_id, occurred_at);

CREATE OR REPLACE FUNCTION identity_schema.prevent_user_provisioning_audit_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'User provisioning audit records are append-only';
END;
$$;

CREATE TRIGGER user_provisioning_audit_append_only
    BEFORE UPDATE OR DELETE ON identity_schema.user_provisioning_audit
    FOR EACH ROW
    EXECUTE FUNCTION identity_schema.prevent_user_provisioning_audit_mutation();

GRANT SELECT, INSERT, UPDATE ON identity_schema.user_provisioning_request
    TO identity_service_provisioner;
GRANT SELECT, INSERT, UPDATE ON identity_schema.user_provisioning_idempotency_record
    TO identity_service_provisioner;
GRANT SELECT, INSERT, UPDATE ON identity_schema.user_provisioning_step
    TO identity_service_provisioner;
GRANT SELECT, INSERT ON identity_schema.user_provisioning_audit
    TO identity_service_provisioner;
```

### 7.2 Ghi chú dữ liệu & bảo mật

- Không lưu mật khẩu, token, secret trong bất kỳ bảng/audit/response nào.
- `username`/`email` là PII; API list/get mask username với người xem không phải owner và mask email; audit không lưu full email/username nếu không cần; retention theo policy.
- `user_identity` hiện có `UNIQUE (issuer, subject)`; khi tạo mapping mới phải xử lý conflict rõ ràng.
- Cần siết quyền DB: hiện V9 cấp `INSERT` toàn bảng `user_identity` cho `identity_service_provisioner`; khi triển khai rộng cần cân nhắc function/SP hoặc trigger giới hạn chỉ insert mapping hợp lệ từ workflow, hoặc tách DB role chuyên dụng.
- `party_id`/`branch_id`/`keycloak_user_id` là logical/external reference; không FK xuyên schema.
- Nếu dùng `initialRoleVersionId`, cần kiểm tra Role Version published/active và toàn bộ permission active trước khi insert assignment; nếu không, để luồng `ASSIGN_ROLE` hiện có xử lý riêng.

### 7.3 Phương án IAM ban đầu (historical proposal)

- Thêm permission vào `identity_schema.permission_catalog`:
  - `user-provisioning:request`
  - `user-provisioning:approve`
  - `user-provisioning:read`
- Tạo Role Version mới (không sửa version đã publish) cho `BANK_TELLER`/`BRANCH_MANAGER` nếu muốn dùng Identity grant; hoặc cấp qua quy trình provisioning hiện có.
- Không seed Role Assignment tự động; không tự cấp quyền cho user mặc định.

---

## 8. Authorization baseline (IMPLEMENTED; live grants remain environment-dependent)

Service kiểm tra active Identity mapping, các grant `user-provisioning:request`, `user-provisioning:approve`, `user-provisioning:read` theo branch scope, và client role `operator` cho apply/activate. Các role assignment/grants cụ thể không được tự động seed; cần xác minh dữ liệu IAM và Keycloak của môi trường trước khi live use.

### 8.1 Permission & Role Version

| Permission code | Enforcement | Mô tả |
|---|---|---|
| `user-provisioning:request` | Grant phải active và khớp branch | Tạo yêu cầu tạo user trong branch |
| `user-provisioning:approve` | Grant phải active và khớp branch | Phê duyệt/từ chối yêu cầu trong branch |
| `user-provisioning:read` | Grant phải active và khớp branch | Xem request/trạng thái trong branch |

- `BANK_TELLER` version mới: `branch:read`, `user-provisioning:request`, `user-provisioning:read`.
- `BRANCH_MANAGER` version mới: `branch:read`, `user-provisioning:approve`, `user-provisioning:read` (và `request` nếu manager cũng tạo request; vẫn không được tự approve).
- Không thêm `user-provisioning:*` vào `RETAIL_CUSTOMER`; khách không được tạo user cho người khác.

### 8.2 Employee ↔ Branch

- Điều kiện tiên quyết: Identity grant `BRANCH` với `scopeId = branchId` active cho nhân viên; Identity mapping active.
- Branch phải tồn tại/ACTIVE (validate qua branch-service `GET /internal/v1/branches/{branchId}/reference` với client role `branch-reference-reader`; nếu không gọi được/cấu hình → `503`, không tạo request).
- Không cho phép nhân viên thao tác ngoài branch được cấp dù biết ID branch khác.
- `operator` apply/activate là IAM back-office, không cần branch grant nhưng phải là người khác requester/approver.

### 8.3 Luồng resolve quyền trong `identity-provisioner`

```mermaid
sequenceDiagram
    participant C as Client (Teller/Approver/Operator)
    participant A as identity-provisioner
    participant ID as identity-service
    participant KC as Keycloak
    participant P as party-service

    C->>A: POST /internal/v1/user-provisioning/requests (Bearer)
    A->>A: JwtDecoder (issuer/audience/subject)
    A->>ID: GET /v1/identity/me (hoặc /internal/v1/principals)
    ID-->>A: userId, partyId, grants
    A->>A: Kiểm tra grant user-provisioning:request scope BRANCH == branchId
    alt Thiếu grant/sai branch
        A-->>C: 403
    end
    A->>P: GET party (nếu LINK_EXISTING_PARTY) / validate ACTIVE INDIVIDUAL
    P-->>A: party info
    A->>A: Tạo request PENDING_APPROVAL + audit + idempotency (transaction ghi)
    A-->>C: 201 Created
```

> Ghi chú: nếu `identity-provisioner` tiếp tục dùng client role `operator`/`approver` cho IAM và dùng Identity grant cho teller/manager, cần thống nhất cách resolve grant (gọi `identity-service` hoặc mở rộng security converter). Không được tin claim `user-provisioning:*` tự khai trong JWT.

---

## 9. Luồng nghiệp vụ chi tiết

### 9.1 AS-IS: operator/approver chỉ gán role cho user đã tồn tại

```mermaid
sequenceDiagram
    participant O as Operator (CLI)
    participant A as identity-provisioner
    participant AP as Approver (CLI)
    participant ID as identity-service
    participant DB as identity_schema

    O->>A: POST /internal/v1/provisioning/requests (ASSIGN_ROLE)
    A->>ID: active mapping check
    A->>DB: insert provisioning_request PENDING_APPROVAL + audit
    A-->>O: requestId, payloadHash
    AP->>A: POST /requests/{id}/approve (approver)
    A->>A: approver != requester + hash check
    A->>DB: insert approval, status APPROVED
    AP-->>A: OK
    O->>A: POST /requests/{id}/apply (operator)
    A->>A: operator != approver + hash check
    A->>DB: insert role_assignment ACTIVE, status COMPLETED
    A-->>O: COMPLETED
```

### 9.2 Teller tạo yêu cầu user (IMPLEMENTED)

```mermaid
sequenceDiagram
    participant T as Teller/RM (BFF)
    participant A as identity-provisioner
    participant ID as identity-service
    participant P as party-service
    participant DB as identity_schema

    T->>A: POST /internal/v1/user-provisioning/requests (Bearer, Idempotency-Key)
    A->>ID: resolve principal/grants
    ID-->>A: grant user-provisioning:request BRANCH=branchId
    A->>P: validate Party (nếu LINK_EXISTING_PARTY)
    A->>DB: insert request PENDING_APPROVAL + audit + idempotency
    A-->>T: 201 requestId/status
```

- Không tạo Keycloak user/Party/mapping ở bước này.
- Nếu Idempotency-Key replay: trả response cũ nếu payload khớp; `409` nếu khác.
- Nếu thiếu KYC/customerRequestReference → `400/422`.

### 9.3 Approver duyệt/từ chối (IMPLEMENTED)

```mermaid
sequenceDiagram
    participant M as Branch Manager/Ops
    participant A as identity-provisioner
    participant ID as identity-service
    participant DB as identity_schema

    M->>A: POST .../requests/{id}/decisions (Bearer, Idempotency-Key, APPROVE)
    A->>ID: resolve principal/grants
    ID-->>A: grant user-provisioning:approve BRANCH=branchId
    A->>DB: BEGIN TX
    A->>DB: SELECT request FOR UPDATE
    A->>A: check status=PENDING_APPROVAL + branch match + approver != initiator
    A->>DB: UPDATE request APPROVED, decision, decidedBy
    A->>DB: INSERT audit REQUEST_APPROVED
    A->>DB: complete idempotency
    A->>DB: COMMIT
    A-->>M: 200 APPROVED
```

- `REJECT` tương tự: cập nhật `REJECTED`, bắt buộc reason, audit `REQUEST_REJECTED`, không tạo user.

### 9.4 IAM operator apply tạo user (saga, IMPLEMENTED)

```mermaid
sequenceDiagram
    participant O as IAM Operator
    participant A as identity-provisioner
    participant ID as identity-service
    participant P as party-service
    participant KC as Keycloak Admin API
    participant DB as identity_schema

    O->>A: POST .../requests/{id}/apply (Bearer, Idempotency-Key, payloadHash)
    A->>ID: resolve principal (operator + active mapping)
    A->>DB: lock request; check APPROVED/PARTIAL + hash + SOD
    alt NEW_CUSTOMER và chưa có party
        A->>P: create Party (idempotent theo requestId)
        P-->>A: partyId
        A->>DB: step PARTY_CREATED SUCCESS
    else LINK_EXISTING_PARTY
        A->>P: validate party ACTIVE INDIVIDUAL
    end
    A->>KC: create user disabled + UPDATE_PASSWORD (service account)
    KC-->>A: keycloakUserId
    A->>DB: step KEYCLOAK_USER_CREATED SUCCESS
    A->>DB: insert user_identity (user_id, issuer, keycloakUserId, partyId, ACTIVE)
    A->>DB: step IDENTITY_MAPPING_CREATED SUCCESS
    opt initialRoleVersionId != null
        A->>DB: insert role_assignment SELF (published/active permissions)
        A->>DB: step ROLE_ASSIGNED SUCCESS
    end
    A->>DB: status READY_TO_ACTIVATE + audit + idempotency
    A-->>O: 200 READY_TO_ACTIVATE
```

- **Không** gọi Keycloak/Party bên trong transaction DB dài; dùng step table + idempotency. Nếu lỗi giữa chừng → status `PARTIAL`, retry an toàn; không tạo user/mapping rác.

### 9.5 Activate user (IMPLEMENTED)

```mermaid
sequenceDiagram
    participant O as IAM Operator
    participant A as identity-provisioner
    participant KC as Keycloak Admin API
    participant DB as identity_schema

    O->>A: POST .../requests/{id}/activate (activationReference)
    A->>A: auth + SOD + status READY_TO_ACTIVATE
    A->>KC: inspect user (disabled, UPDATE_PASSWORD, attributes khớp)
    A->>KC: enable user (giữ UPDATE_PASSWORD)
    A->>DB: status COMPLETED + audit + idempotency
    A-->>O: 200 COMPLETED
```

- User vẫn phải đổi mật khẩu tạm ở lần đăng nhập đầu; không trả mật khẩu trong API.

### 9.6 Lỗi & retry

```mermaid
flowchart TD
    S[APPLY request] --> V{Request APPROVED/PARTIAL?}
    V -- Không --> E1[409 REQUEST_NOT_APPROVED]
    V -- Có --> S2{Operator != requester/approver?}
    S2 -- Không --> E2[403 SEPARATION_OF_DUTIES]
    S2 -- Có --> P{Party OK?}
    P -- Không --> F1[PARTIAL / 422]
    P -- Có --> K{Keycloak user tạo OK?}
    K -- Không --> F2[PARTIAL / 503 hoặc 409]
    K -- Có --> M{Mapping insert OK?}
    M -- Không --> F3[PARTIAL / 409 conflict]
    M -- Có --> R{Initial role OK?}
    R -- Không --> F4[PARTIAL / rollback step]
    R -- Có --> OK[READY_TO_ACTIVATE]
```

- Retry dùng cùng requestId + Idempotency-Key; không tạo trùng Keycloak user/Party/mapping.
- Nếu Keycloak đã tạo user nhưng DB lỗi, step `KEYCLOAK_USER_CREATED` giúp resume; verify user trước khi tạo lại.

### 9.7 Phase 2 (đề xuất): Self-registration/eKYC

```mermaid
sequenceDiagram
    participant C as Customer
    participant BFF as Internet Banking BFF
    participant EKYC as eKYC/OTP Provider
    participant A as identity-provisioner
    participant KC as Keycloak
    participant P as party-service

    C->>BFF: Đăng ký (CCCD, OTP, consent)
    BFF->>EKYC: Xác minh danh tính/OTP
    EKYC-->>BFF: Verified + reference
    BFF->>A: Tạo self-registration request (eKYC reference)
    A->>P: Tạo Party
    A->>KC: Tạo user disabled + UPDATE_PASSWORD
    A->>A: Mapping + role RETAIL_CUSTOMER SELF
    A->>KC: Enable sau khi khách xác minh/đổi mật khẩu
    A-->>C: Hoàn tất đăng ký
```

> Phase 2 chưa triển khai; cần rate limiting, chống trùng CCCD/email, consent, audit, và tích hợp eKYC thật.

---

## 10. Kiểm thử (Test Plan)

### 10.1 Unit tests

- `UserProvisioningAuthorizationService`:
  - Teller có `user-provisioning:request` đúng branch → pass.
  - Thiếu grant/sai branch → 403.
  - Manager có `user-provisioning:approve` đúng branch → pass; khác branch → 403.
  - Customer token gọi API tạo request → 403.
  - Active mapping inactive/không resolve → 403/503; không fallback claim.
  - `operator` apply/activate thiếu client role → 403; không active mapping → 403.
- `UserProvisioningService`:
  - Request `NEW_CUSTOMER`/`LINK_EXISTING_PARTY` validation; thiếu KYC/customerRequestReference → 400/422.
  - Maker-checker: approver = requester → 403/409; operator = requester/approver → 403/409.
  - Request chưa approve → apply 409; reject terminal → không approve/apply lại.
  - Idempotency: cùng key + payload → replay; khác payload → 409; key rỗng/quá 128 → 400.
  - Username/email/mapping trùng → 409.
  - Keycloak user disabled + `UPDATE_PASSWORD`; không trả password.
  - Activate chỉ khi READY_TO_ACTIVATE + activationReference + Keycloak checks pass.

### 10.2 Integration tests (Postgres/Testcontainers, Keycloak mock hoặc Testcontainers Keycloak nếu có)

- Migration V14/V15 chạy sạch trên schema hiện có; trigger audit chặn UPDATE/DELETE.
- Tạo request → không có row `user_identity`/Keycloak user/Party mới.
- Approve → request APPROVED, chưa tạo user.
- Apply `NEW_CUSTOMER` → Party + Keycloak user disabled + `user_identity` + optional role assignment; request READY_TO_ACTIVATE; audit/step đầy đủ.
- Apply `LINK_EXISTING_PARTY` → không tạo Party mới; mapping trỏ đúng partyId.
- Apply trùng lặp cùng idempotency key → không tạo 2 user/Party.
- Lỗi giữa chừng (Keycloak/Party unavailable) → request PARTIAL; retry không tạo trùng; verify idempotent.
- Activate → Keycloak user enabled, vẫn UPDATE_PASSWORD; request COMPLETED.
- Reject → không tạo user; request REJECTED; không thể approve/apply.
- Maker-checker violation → không đổi trạng thái.
- Branch mismatch → 403/404, không lộ request branch khác.
- Existing tests `ProvisioningService` (`ASSIGN_ROLE`/`REVOKE_ASSIGNMENT`) vẫn pass.

### 10.3 Security tests

- Token thiếu audience `identity-provisioner` → 401.
- Token teller gọi approve/apply/activate → 403.
- Token operator gọi request/approve nghiệp vụ → 403 (trừ khi có grant tương ứng).
- Không có wildcard/claim fallback: thêm claim `user-provisioning:approve` trong JWT không có Identity grant → 403.
- Không log token/secret/password/temporary password; correlation ID có trong audit.
- List/get trả email/username masked; không trả dữ liệu branch khác.
- Audit append-only; UPDATE/DELETE bị trigger chặn.
- DB privilege: `identity_service_app` không ghi được; `identity_service_provisioner` chỉ ghi bảng workflow + insert mapping theo cơ chế đã siết.
- Keycloak Admin service account không lộ secret; không dùng ngoài workflow.

### 10.4 E2E / contract (đề xuất)

- Teller tạo request → manager approve → IAM operator apply → activate → user login lần đầu bắt đổi mật khẩu → Identity `/v1/identity/me` trả đúng userId/partyId/grants.
- Teller tạo request → manager reject → không có user/Party; teller/manager xem REJECTED.
- Request `LINK_EXISTING_PARTY` → user mới map đúng Party cũ, không tạo Party trùng.
- Retry apply sau lỗi Keycloak/Party → chỉ có 1 user/Party/mapping.
- Existing Retail Seed local flow vẫn hoạt động; không bị ảnh hưởng bởi workflow mới.
- CI: chạy test identity-service + identity-provisioner + frontend (nếu có UI).

---

## 11. Kế hoạch triển khai theo bước (Implementation Checklist)

> Đây là checklist thiết kế ban đầu được giữ làm lịch sử, không phải backlog hiện tại; nhiều mục đã được triển khai và checkbox không được cập nhật theo từng thay đổi. Trạng thái code/P0 hiện tại nằm ở Mục 0; live configuration và test evidence được ghi riêng.

### Phase 0 — Chốt quyết định & điều kiện tiên quyết

- [ ] Chốt tên permission: `user-provisioning:request` / `approve` / `read` và role nào được dùng.
- [ ] Chốt mô hình: mở rộng `identity-provisioner` hay tạo service/module `user-provisioning` riêng; có dùng chung DB `identity_schema` không.
- [ ] Chốt cơ chế resolve Identity grant cho teller/manager (gọi `identity-service` hay mở rộng security converter; dual audience).
- [ ] Chốt cơ chế employee ↔ branch (Identity `BRANCH` grant; có cần employee profile riêng).
- [ ] Chốt nguồn `kycReference`/`customerRequestReference`/`activationReference`; ai xác minh KYC/OTP.
- [ ] Chốt có gộp `initialRoleVersionId` vào request hay tách luồng `ASSIGN_ROLE` hiện có.
- [ ] Chốt activation flow: ai gọi activate, cần bằng chứng gì, có gửi invitation/OTP không.
- [ ] Chốt policy PII/retention, mask email/username, lưu audit bao lâu.
- [ ] Chốt Keycloak service account least privilege (`manage-users`), secret storage, không dùng chung với Retail Seed nếu có thể.
- [ ] Provision Keycloak clients/roles/audience cho teller/admin (nếu dùng UI) và `identity-provisioner-cli` cho operator/approver; xác minh trên realm.
- [ ] Chốt có làm UI Teller/Admin trong cùng đợt hay backend API + tests trước.

### Phase 1 — Identity & phân quyền

- [ ] Thêm migration V15 seed permission `user-provisioning:*` vào `permission_catalog`.
- [ ] Tạo Role Version mới cho `BANK_TELLER`/`BRANCH_MANAGER` (không sửa version đã publish), publish đúng quy trình; không seed assignment tự động.
- [ ] Cập nhật `docs/database/AUTHORIZATION-DATA-DICTIONARY.md` và test cho permission mới.
- [ ] Xác nhận `IdentityPrincipalService` trả grant `BRANCH` cho nhân viên; viết test resolve.
- [ ] Siết quyền DB `INSERT` trên `identity_schema.user_identity` (hiện V9 cấp table-wide cho provisioner); cân nhắc function/trigger/role chuyên dụng.

### Phase 2 — Provisioner/backend

- [ ] Thêm migration V14 `user_provisioning_request`, idempotency, step, audit + trigger append-only + grant.
- [ ] Thêm domain: `UserProvisioningRequest`, `UserProvisioningStatus`, `UserProvisioningDecision`, response DTO.
- [ ] Thêm repository `JdbcUserProvisioningRepository`: insert/find/list/lock (`FOR UPDATE`), update status, step upsert, idempotency.
- [ ] Thêm `UserProvisioningAuthorizationService`: resolve principal/grants; requireRequest/requireDecision/requireRead/requireOperator.
- [ ] Thêm `UserProvisioningService`:
  - `createRequest` (validate trước tx, idempotency, audit).
  - `decide` (lock, maker-checker, APPROVE/REJECT, audit).
  - `apply` (saga Party → Keycloak disabled user → mapping → optional role assignment; PARTIAL retry).
  - `activate` (verify + enable Keycloak; COMPLETED).
  - `get/list` (branch scope, PII mask).
- [ ] Thêm `UserProvisioningController` các endpoint mục 6.2.
- [ ] Thêm exception handler mapping 400/403/404/409/422/503 và correlation ID; thống nhất `X-Correlation-Id`/`X-Correlation-ID`.
- [ ] Mở rộng Keycloak Admin client cho user create/read/update (tách khỏi Retail Seed local-only; cấu hình service account riêng, không hardcode `demo-customer-01`).
- [ ] Tích hợp Party service tạo/validate Party idempotent; không gọi HTTP trong transaction ghi dài.
- [ ] Giữ nguyên `ProvisioningController`/`ProvisioningService` hiện có; đảm bảo test cũ pass.
- [ ] Cập nhật OpenAPI/API docs (nếu api-docs proxy tự lấy springdoc thì kiểm tra).

### Phase 3 — Frontend (nếu làm UI)

- [x] Teller Portal: trang tạo yêu cầu user, danh sách request branch, trạng thái; BFF gọi API server-side, gửi `Idempotency-Key`.
- [x] Admin/Branch Manager Portal: trang duyệt/từ chối request; nút APPROVE/REJECT + reason; không cho client tự quyết định quyền.
- [x] IAM/Operations: trang/màn hình apply/activate (hoặc CLI) cho operator; hiển thị lỗi rõ ràng 403/409/422/503.
- [x] Không log token/PII/password; xóa `console.log` token ở frontend nếu còn (theo báo cáo phân tích).
- [x] UI không cho chọn branch tùy ý ngoài session/grant; server vẫn enforce.

Ghi chú Phase 3:
- BFF routes nằm trong `frontend/apps/teller-portal/src/app/api/user-provisioning/**` và `frontend/apps/admin-portal/src/app/api/user-provisioning/**`; token chỉ đọc từ cookie server-side, browser chỉ gọi same-origin BFF.
- Cấu hình bắt buộc khi chạy UI: `IDENTITY_PROVISIONER_API_BASE_URL` (HTTPS trừ loopback dev) và `USER_PROVISIONING_BRANCH_ID` (UUID) trong `.env` của từng app; `branchId` không nhận từ browser và list API được BFF gắn từ cấu hình này. Backend vẫn kiểm tra `user-provisioning:request|approve|read` và branch grant.
- Apply/activate hiển thị ở trang IAM/Operations của Admin Portal; operator cần Keycloak client role `operator` trên `identity-provisioner-cli` (hoặc `provisioner.security.cli-client-id`) cùng Identity mapping active và separation of duties. Phần provision client/role/audience trên realm Keycloak vẫn nằm ở Phase 0 (chưa tự động hóa trong repo).

### Phase 4 — Test, audit & rollout

- [ ] Unit/integration/security tests theo Mục 10.
- [ ] Cập nhật CI: chạy test identity-service + identity-provisioner; thêm frontend job nếu có UI.
- [ ] Feature flag/rollout: bật permission/role cho pilot branch; theo dõi audit; chưa bật cho production khi chưa có KYC/activation thật.
- [ ] Tài liệu vận hành: quy trình teller tạo request, manager duyệt, operator apply/activate, xử lý PARTIAL/retry, thu hồi quyền, break-glass.
- [ ] Không chạy migration production khi chưa backup/review; tuân thủ quy trình migration hiện tại (`identity-service` tắt Flyway — cần chạy migrator theo README).

---

## 12. Tiêu chí chấp nhận (Acceptance Criteria)

- **AC-001**: Không có endpoint nào cho phép tạo trực tiếp Keycloak user/`user_identity` ngoài workflow request → approve → apply.
- **AC-002**: Teller có `user-provisioning:request` đúng branch tạo được request `PENDING_APPROVAL`; không tạo Keycloak user/Party/mapping ở bước này.
- **AC-003**: Teller thiếu grant/sai branch bị 403; không thấy request branch khác.
- **AC-004**: Approver cùng branch APPROVE được request của người khác; request chuyển `APPROVED`; không tạo user ở bước duyệt.
- **AC-005**: Approver không thể tự duyệt request do chính mình tạo (403/409).
- **AC-006**: REJECT bắt buộc reason; request `REJECTED`, không tạo user, không thể approve/apply lại.
- **AC-007**: IAM operator apply request đã approve tạo đúng Party (nếu `NEW_CUSTOMER`), Keycloak user disabled + `UPDATE_PASSWORD`, `user_identity` mapping đúng `partyId`, optional role assignment; request `READY_TO_ACTIVATE`.
- **AC-008**: Operator không thể apply/activate nếu là requester/approver (SOD) hoặc thiếu role/active mapping.
- **AC-009**: Retry apply sau lỗi không tạo trùng Keycloak user/Party/mapping; idempotency replay trả đúng response cũ; cùng key khác payload → 409.
- **AC-010**: Activate chỉ thành công khi request READY_TO_ACTIVATE, có activationReference, Keycloak user disabled + `UPDATE_PASSWORD` + attributes khớp; sau activate user login được và bắt đổi mật khẩu.
- **AC-011**: Không trả/lưu mật khẩu, token, secret trong response/audit/log; PII được mask trong list/get.
- **AC-012**: Mọi hành động có `correlationId`, actor, branchId; audit append-only, không sửa/xóa được.
- **AC-013**: Không có đường vòng cho IT/System Admin/Platform Admin/operator/approver tạo user ngoài workflow nếu không có grant/quy trình.
- **AC-014**: Existing `ProvisioningService` (role assignment/revocation), Retail Seed local, Identity read API và Account opening tests vẫn pass.

---

## 13. Rủi ro & lưu ý

| Rủi ro | Mức độ | Giảm thiểu |
|---|---|---|
| Tạo user trực tiếp không qua maker-checker | CRITICAL | Không expose API create trực tiếp; chỉ workflow request → approve → apply; test negative |
| Lộ mật khẩu tạm/token/secret trong response/audit/log | CRITICAL | Không trả password; Keycloak tạo password tạm và `UPDATE_PASSWORD`; không log secret; secret store |
| Keycloak service account `manage-users` bị lạm dụng | HIGH | Tách service account riêng, least privilege, network restriction, audit, không expose credential |
| Quyền DB `INSERT` table-wide trên `user_identity` (V9) | HIGH | Siết bằng function/trigger/role chuyên dụng; review trước khi mở rộng |
| Self-approval / SOD bị bỏ qua | HIGH | Kiểm tra `approver != requester`, `operator != requester/approver`; test bắt buộc |
| Gọi Keycloak/Party trong transaction DB dài → lock/rollback phức tạp | HIGH | Step table + saga + idempotent retry; không giữ lock khi gọi HTTP |
| Tạo trùng user/mapping khi retry | HIGH | Idempotency key + request status + verify Keycloak/mapping trước khi tạo; unique `(issuer, subject)` |
| PII (email/username) lộ trong list/audit | MEDIUM | Mask; tối thiểu hóa dữ liệu; retention; phân quyền branch |
| Không có eKYC/OTP thật ở Phase 1 | MEDIUM | Phase 1 chỉ staff-assisted + activationReference; không tuyên bố production-ready; Phase 2 eKYC |
| Token/claim fallback hoặc thiếu audience | HIGH | Resolve Identity grant; validate audience; test claim giả mạo |
| Frontend log token (`auth.ts`) | HIGH | Xóa log token trước khi triển khai UI; không log PII |
| Role version DRAFT/không publish đúng quy trình | MEDIUM | Tạo version mới, publish có kiểm soát; không sửa version cũ |
| Break-glass admin tạo user ngoài luồng | HIGH | Quy trình riêng có ticket/phê duyệt/audit/thời hạn; không dùng chung API |

---

## 14. Câu hỏi cần chốt trước khi code

1. Có đồng ý mở rộng `identity-provisioner` với workflow mới thay vì tạo service riêng không? Có dùng chung `identity_schema` không?
2. Có đồng ý permission mới `user-provisioning:request` / `approve` / `read` scope `BRANCH` không? Role nào được tạo request/duyệt?
3. Cơ chế resolve Identity grant cho teller/manager: gọi `identity-service` từ provisioner hay mở rộng security converter? Token cần dual audience không?
4. Nhân viên được gán chi nhánh bằng Identity `BRANCH` grant hay cần bảng employee profile riêng?
5. Nguồn `kycReference`, `customerRequestReference`, `activationReference` lấy từ hệ thống nào? Có cần lưu file/evidence không?
6. Phase 1 chỉ hỗ trợ khách cá nhân (`INDIVIDUAL`) và `NEW_CUSTOMER`/`LINK_EXISTING_PARTY` đúng không? Tổ chức/người giám hộ để Phase 2?
7. Có gộp `initialRoleVersionId` vào request user provisioning hay tách thành request `ASSIGN_ROLE` hiện có?
8. Ai được gọi `apply`/`activate`: IAM operator qua CLI/UI, hay tự động worker sau approve? Có yêu cầu 3-eyes (operator khác cả requester và approver) không?
9. Activation flow: dùng OTP/email invitation hay chi nhánh xác minh? Có cần lưu `activationReference` bắt buộc không?
10. Có làm UI Teller/Admin trong cùng đợt hay chỉ backend API + tests trước?
11. Chính sách PII/mask/retention cho username/email/audit là gì?
12. Có cần endpoint disable/lock/unlock user trong Phase 1 hay để Phase 2?
13. Có cần hỗ trợ nhiều user cho cùng một Party ngay Phase 1 không? (Schema hiện cho phép `party_id` không unique.)
14. Có cần thay đổi V9 grant `INSERT ON user_identity` trước khi triển khai không? Cách siết cụ thể?

---

## 15. File tham chiếu hiện có trong repo

- `services/identity-service/README.md`
- `services/identity-service/src/main/java/com/banking/platform/identity/web/IdentityPrincipalController.java`
- `services/identity-service/src/main/java/com/banking/platform/identity/application/IdentityPrincipalService.java`
- `services/identity-service/src/main/resources/db/migration/V1__create_identity_mapping_and_grants.sql`
- `services/identity-service/src/main/resources/db/migration/V5__create_provisioning_state.sql`
- `services/identity-service/src/main/resources/db/migration/V6__grant_provisioner_identity_and_assignment_access.sql`
- `services/identity-service/src/main/resources/db/migration/V9__create_retail_seed_workflow.sql`
- `services/identity-service/src/main/resources/db/migration/V10__enable_scoped_retail_transfer_authorization.sql`
- `services/identity-provisioner/README.md`
- `services/identity-provisioner/src/main/java/com/banking/platform/identityprovisioner/web/ProvisioningController.java`
- `services/identity-provisioner/src/main/java/com/banking/platform/identityprovisioner/web/RetailSeedController.java`
- `services/identity-provisioner/src/main/java/com/banking/platform/identityprovisioner/application/ProvisioningService.java`
- `services/identity-provisioner/src/main/java/com/banking/platform/identityprovisioner/application/RetailSeedService.java`
- `services/identity-provisioner/src/main/java/com/banking/platform/identityprovisioner/config/ProvisionerSecurityConfiguration.java`
- `services/identity-provisioner/src/main/java/com/banking/platform/identityprovisioner/integration/OidcKeycloakAdminClient.java`
- `services/identity-provisioner/src/main/java/com/banking/platform/identityprovisioner/persistence/JdbcProvisioningRepository.java`
- `services/identity-provisioner/src/main/java/com/banking/platform/identityprovisioner/persistence/JdbcRetailSeedStore.java`
- `tools/identity-provisioner-cli/README.md`
- `deploy/local/keycloak/realm-core-banking.json`
- `services/party-service/src/main/java/com/banking/platform/party/web/PartyController.java`
- `services/party-service/src/main/java/com/banking/platform/party/application/PartyService.java`
- `docs/database/AUTHORIZATION-DATA-DICTIONARY.md`
- `docs/reports/archive/THREE-FRONTENDS-IMPLEMENTATION-REPORT.md`
- `docs/specifications/account/account-opening.md`
- `docs/reports/archive/SOURCE_CODE_ANALYSIS-2026-12-23.md`
