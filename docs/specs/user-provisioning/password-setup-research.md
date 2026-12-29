# Nghiên cứu: Thiết lập mật khẩu lần đầu bằng Keycloak `execute-actions-email` (Keycloak 26.1.3)

> Trạng thái: **Research / Proposal** (không triển khai code).  
> Ngày: 2026-12-28  
> Phạm vi: self-registration flow của Internet Banking (`identity-provisioner` + `frontend/apps/internet-banking`) và tích hợp Keycloak Admin API.

## 1. Tóm tắt điều hành

- **AS-IS (bằng chứng code):** self-registration tạo Keycloak user `enabled=false`, `requiredActions=["UPDATE_PASSWORD"]`, **không tạo password/credential**, sau Verify OTP thì `enableUser()` ngay. Không có API gửi email đặt mật khẩu. Xem `SelfRegistrationService`, `OidcUserProvisioningKeycloakClient`.
- **Khoảng trống chính:** user được kích hoạt nhưng hệ thống không chủ động cấp đường dẫn đặt mật khẩu. UX hiện nói “lần đầu đăng nhập sẽ yêu cầu đổi mật khẩu” (`register/complete/page.tsx`), nhưng không có cơ chế đảm bảo user có thể đặt password lần đầu an toàn/đúng kỳ vọng.
- **TO-BE đề xuất:** sau khi OTP verify thành công và user Keycloak đã được tạo, backend gọi Keycloak Admin REST API `PUT /admin/realms/{realm}/users/{id}/execute-actions-email` với body `["UPDATE_PASSWORD"]` (và `client_id`, `redirect_uri`, `lifespan` có kiểm soát) để gửi email action link. Keycloak quản lý credential; Core Banking chỉ điều phối trạng thái/idempotency/audit.
- **Điểm cần xác minh runtime (Keycloak 26.1.3 + realm config thực tế):** hành vi `UPDATE_PASSWORD` khi user chưa có password hiện hữu; cấu hình SMTP/email theme; redirect URI hợp lệ cho client; TTL action token; hành vi khi user đã có password/click lại link.

## 2. Nguồn tham khảo chính thức (Keycloak)

> Ghi chú version: yêu cầu nghiên cứu nêu **Keycloak 26.1.3**. Tôi đã kiểm tra tài liệu chính thức Keycloak online; trang REST API versioned `26.1.3` theo path `/docs-api/26.1.3/rest-api/index.html` trả 404 tại thời điểm kiểm tra, nên bằng chứng endpoint signature dưới đây lấy từ **Keycloak Admin REST API (latest docs page)** và cần được chốt lại trên môi trường/docs 26.1.3 nội bộ khi triển khai. Các link 26.1.x release/server docs được dùng để đối chiếu ngữ cảnh.

| Nguồn | Nội dung dùng cho nghiên cứu | Ghi chú |
|---|---|---|
| https://www.keycloak.org/docs-api/latest/rest-api/index.html (mục `PUT /admin/realms/{realm}/users/{user-id}/execute-actions-email`) | Signature endpoint: path `realm`, `user-id`; query `client_id`, `lifespan` (seconds), `redirect_uri`; body `string[]`; response `204 No Content`, `400 Bad Request`. Mô tả: gửi email chứa link để user thực hiện required actions; `redirectUri` và `clientId` optional; nếu không có redirect sẽ không có link quay lại; redirect URI phải hợp lệ cho `clientId`. | **Tài liệu chính thức** (latest). Cần xác nhận tương đương trên 26.1.3 runtime. |
| https://www.keycloak.org/docs/latest/server_admin/index.html | Server Admin Guide: mô tả required actions (vd `UPDATE_PASSWORD`), cấu hình required action, email/SMTP realm, forgot password, action token/lifespan liên quan admin-initiated actions. (Trang rất lớn; dùng để đối chiếu khái niệm). | **Tài liệu chính thức**. |
| https://www.keycloak.org/docs/latest/server_admin/#_email | Cấu hình SMTP cho realm (bắt buộc để gửi email action/reset). | **Tài liệu chính thức**. |
| https://www.keycloak.org/docs/latest/server_admin/#con-required-actions_server_administration_guide | Required actions (`Update Password`/`UPDATE_PASSWORD`) và cách áp dụng. | **Tài liệu chính thức**. |
| https://www.keycloak.org/docs/latest/server_admin/#proc-setting-default-required-actions_server_administration_guide | Default required actions / max age / behavior. | **Tài liệu chính thức**. |
| https://www.keycloak.org/2025/02/keycloak-2613-released (release notes 26.1.3) | Ngữ cảnh bản 26.1.3 (không thấy thay đổi signature execute-actions-email; dùng làm mốc version). | **Tài liệu chính thức**. |

### 2.1 API `execute-actions-email` (tóm tắt từ docs chính thức)

**Endpoint:** `PUT /admin/realms/{realm}/users/{user-id}/execute-actions-email`

**Path params:**
- `realm` (required): realm name (không phải id).
- `user-id` (required).

**Query params (optional):**
- `client_id`: client id dùng làm ngữ cảnh action.
- `lifespan`: số giây token hết hạn.
- `redirect_uri`: URI redirect sau khi hoàn tất action.

**Body:** JSON array of strings, ví dụ `["UPDATE_PASSWORD"]`.

**Response:**
- `204 No Content`: thành công (request được chấp nhận/gửi xử lý theo phía Keycloak).
- `400 Bad Request`.

**Ràng buộc theo docs:**
- `redirect_uri` phải là URI hợp lệ cho `clientId` được chọn.
- Nếu không truyền redirect, user sẽ không có link quay lại app sau khi hoàn tất action.
- Email action link phụ thuộc khả năng Keycloak gửi email (SMTP realm phải cấu hình đúng).

**Suy luận cần xác minh:** các lỗi thực tế có thể gặp thêm `401/403` (token admin thiếu quyền), `404` (user/realm không tồn tại), `500` (SMTP lỗi). Cần test trên 26.1.3.

## 3. Bằng chứng AS-IS (source code)

### 3.1 Self-registration backend

| Thành phần | Bằng chứng |
|---|---|
| Public API | `SelfRegistrationController` expose `POST /v1/user-provisioning/self-registration` và `POST /{requestId}/verify-otp` (`/v1/user-provisioning/self-registration/...`). |
| Security | `ProvisionerSecurityConfiguration` `permitAll()` cho 2 endpoint self-registration; còn lại authenticated. |
| Register | `SelfRegistrationService.register()` validate, idempotency theo IP+key+payload hash, rate limit theo IP, check duplicate username/email, tạo request `PENDING_OTP_VERIFICATION`, sinh OTP 6 số (SHA-256+salt, TTL 15m), lưu OTP, publish Kafka OTP event, trả `requestId/maskedEmail/otpExpiresAt`. **Không tạo Keycloak user/Party/mapping.** |
| Verify OTP | `verifyOtp()` validate OTP, idempotency theo requestId+action+key, cho phép trạng thái `PENDING_OTP_VERIFICATION|PARTIAL|OTP_VERIFIED`; redeem OTP 1 lần; set `OTP_VERIFIED`; gọi `runApplySaga()` rồi `activateUser()`; trả `COMPLETED`. |
| Saga | `runApplySaga()` tạo Party nếu cần (`partyDataJson`), tạo Keycloak disabled user nếu chưa có (`createDisabledUser`), insert identity mapping active, `recordApplied()`. |
| Activate | `activateUser()` inspect Keycloak user; nếu chưa enabled thì `enableUser()`; rồi `recordActivated(..., "SELF_REGISTRATION_OTP_VERIFIED")`. Lỗi Keycloak => fail closed, 503, để retry. |
| Không có password logic | Không có method gọi set password/reset/execute-actions-email. Không có field password trong request/response domain. |

### 3.2 Keycloak Admin client (provisioning)

`UserProvisioningKeycloakClient` (port):
- `createDisabledUser(CreateKeycloakUserRequest)` — "Create a disabled Keycloak user with UPDATE_PASSWORD required."
- `inspectUser(UUID)`
- `enableUser(UUID)` — "Enable a Keycloak user. The user must be disabled with UPDATE_PASSWORD."
- Không có API credential/reset/action-email.

`OidcUserProvisioningKeycloakClient`:
- `createDisabledUser`: tạo user `enabled=false`, `emailVerified=false`, `requiredActions=["UPDATE_PASSWORD"]`, attributes `partyId`, `provisioningRequestId`; **không credentials**; POST `/admin/realms/{realm}/users`.
- `enableUser`: GET user, bắt buộc `passwordUpdateRequired` còn true, nếu enabled thì return; PUT user set `enabled=true` (copy object). **Không gửi email, không set password.**

`StubUserProvisioningKeycloakClient`: ném `KEYCLOAK_CLIENT_NOT_CONFIGURED` khi admin chưa cấu hình.

### 3.3 Đối chiếu với retail seed/staff provisioning

- `OidcKeycloakAdminClient.createUser()` (retail seed) **có** tạo credential password tạm (`type=password`, `temporary=true`, value từ config) + `UPDATE_PASSWORD`; dùng cho local demo seed.
- `UserProvisioningService.activate()` (staff flow) cũng chỉ inspect/enable và yêu cầu `UPDATE_PASSWORD` còn tồn tại; không set password.
- Điều này cho thấy codebase đã có pattern "enable + UPDATE_PASSWORD" nhưng **chưa có pattern self-service password setup email**.

### 3.4 Frontend/Auth

- `frontend/apps/internet-banking/src/auth.ts`: NextAuth Keycloak OIDC, PKCE/state/nonce, public client (`clientSecret=""`, `token_endpoint_auth_method: "none"`), session JWT, lưu `accessToken/idToken`. Không có flow password.
- `login/page.tsx`: chỉ có nút `signIn("keycloak")`.
- `register/complete/page.tsx`: thông báo "Lần đầu tiên đăng nhập, hệ thống sẽ yêu cầu bạn đổi mật khẩu..." rồi link sang `/login`.
- BFF routes `/api/register` và `/api/register/[requestId]/verify` chỉ proxy sang identity-provisioner, không xử lý password.

### 3.5 Realm/config hiện tại

- `deploy/local/keycloak/realm-core-banking.json`: `registrationAllowed=false`, `resetPasswordAllowed=false`, `loginWithEmailAllowed=true`; **không thấy block `smtpServer`**.
- `application.yml` identity-provisioner: có config Keycloak admin URL/realm/client credentials cho user-provisioning; có self-registration rate limit; **không có config cho execute-actions redirect/client/lifespan**.
- Không có biến/config SMTP trong repo app cho Keycloak realm provisioning (SMTP là cấu hình Keycloak realm, không phải app code hiện tại).

## 4. Phân tích gap AS-IS

| # | Gap | Tác động | Bằng chứng |
|---|---|---|---|
| G1 | Không có password/credential khi tạo user self-registration | User có thể không đăng nhập được dù status COMPLETED/Keycloak enabled | `OidcUserProvisioningKeycloakClient.createDisabledUser()` không set credentials |
| G2 | Không có call `execute-actions-email` | Không có email đặt mật khẩu chủ động | Không có method/API trong port/client/service |
| G3 | UI nói "đăng nhập sẽ yêu cầu đổi mật khẩu" nhưng không có cơ chế set password ban đầu | UX sai kỳ vọng/rủi ro kẹt onboarding | `register/complete/page.tsx` |
| G4 | Realm local không bật reset password, không có SMTP trong realm JSON | Không thể dựa vào forgot-password/action email nếu chưa cấu hình Keycloak | `realm-core-banking.json` |
| G5 | OTP publish trong transaction (comment TODO outbox) | Có thể mất/dup event khi lỗi biên; tương tự với password action email nếu thêm sau này | `SelfRegistrationService.register()` comment |
| G6 | Không có trạng thái riêng cho password setup | Không quan sát được "user created but password email failed" | domain/status hiện chỉ tới COMPLETED/REJECTED/PARTIAL/... |

## 5. TO-BE đề xuất (phương án khuyến nghị)

### 5.1 Nguyên tắc

- **Keycloak là hệ thống quản lý credential duy nhất.** Core Banking không sinh/lưu/trả password.
- **OTP verify chỉ chứng minh kiểm soát email/sở hữu đăng ký**; mật khẩu được đặt qua Keycloak action link.
- **Tách trạng thái "đăng ký đã xác minh" khỏi "đã đặt mật khẩu"** nếu cần vận hành/support; tối thiểu phải có audit/idempotency cho trigger email.
- **Fail closed / observable:** nếu không trigger được password setup email, không báo "đã sẵn sàng đăng nhập" một cách mơ hồ.

### 5.2 Flow đề xuất

**Phương án A (khuyến nghị): OTP verify -> tạo/enable user -> trigger execute-actions-email(UPDATE_PASSWORD).**

1. User submit Register form -> backend tạo request `PENDING_OTP_VERIFICATION`, gửi OTP.
2. User verify OTP.
3. Backend apply saga: tạo Party (nếu cần), tạo Keycloak user disabled + `UPDATE_PASSWORD` required action, insert identity mapping. (giữ như AS-IS)
4. Backend enable Keycloak user (hoặc enable sau trigger; cần chọn 1 và kiểm chứng). 
5. Backend gọi `execute-actions-email` cho user với `["UPDATE_PASSWORD"]`, `client_id=core-banking-web` (hoặc client chuyên biệt), `redirect_uri=<internet-banking login/callback URL hợp lệ>`, `lifespan` ngắn (vd 900-3600s, theo policy).
6. Backend lưu trạng thái/audit `PASSWORD_SETUP_EMAIL_SENT` (hoặc tương đương) và trả response cho UI.
7. User mở email, đặt password trên Keycloak.
8. User đăng nhập qua `/login` -> Auth.js OIDC Keycloak.

**Lý do chọn A:**
- Không cần tạo temporary password.
- Không cần Core Banking biết credential.
- Tận dụng Keycloak action token + UI chuẩn.
- Phù hợp với việc realm đã có email login và Keycloak đang là IdP.

**Phương án B (dự phòng):** tạo temporary password ngẫu nhiên một lần + `UPDATE_PASSWORD` required action, user login và bị ép đổi password. Không khuyến nghị cho self-service public vì phải phân phối secret tạm thời an toàn; pattern retail seed hiện chỉ phù hợp local demo và đang lấy password từ config.

### 5.3 Quyết định thiết kế cần chốt trước khi implement

1. **Khi nào gọi execute-actions-email?** Sau `enableUser()` hay trước? (khuyến nghị: sau khi user tồn tại và đã có trạng thái rõ; thử nghiệm xem Keycloak 26.1.3 có gửi action email cho disabled user hay yêu cầu enabled).
2. **Client/redirect:** dùng `core-banking-web` public client + redirect URI về `/login` hoặc trang post-password-setup. Redirect URI phải nằm trong danh sách valid redirect URIs của client.
3. **Lifespan:** bao nhiêu giây (15m/1h/24h)? cân bằng UX và bảo mật.
4. **Có set `emailVerified=true` sau OTP verify không?** OTP đã xác minh email sở hữu; có thể cân nhắc set khi tạo/update user. Cần đánh giá tác động.
5. **Có cho resend không?** nếu có, cần endpoint riêng + rate limit + idempotency.
6. **Hành vi khi email gửi thất bại:** request ở trạng thái nào (`PARTIAL_PASSWORD_SETUP`?) và có retry tự động không.

## 6. Sequence Diagram (TO-BE đề xuất)

```mermaid
sequenceDiagram
    autonumber
    actor U as User (Browser)
    participant FE as Internet Banking (Next.js)
    participant BFF as BFF /api/register*
    participant PR as identity-provisioner
    participant DB as Provisioner DB
    participant KC as Keycloak Admin API
    participant NS as Notification/Kafka (OTP)
    participant SMTP as SMTP/Email (Keycloak)

    U->>FE: Nhập form đăng ký
    FE->>BFF: POST /api/register (Idempotency-Key)
    BFF->>PR: POST /v1/user-provisioning/self-registration
    PR->>DB: validate + rate limit + insert PENDING_OTP_VERIFICATION + store OTP hash
    PR->>NS: publish OTP event
    NS-->>U: OTP email
    PR-->>FE: 201 {requestId, maskedEmail, otpExpiresAt}

    U->>FE: Nhập OTP
    FE->>BFF: POST /api/register/{requestId}/verify
    BFF->>PR: POST /v1/.../verify-otp
    PR->>DB: verify OTP (atomic redeem), set OTP_VERIFIED
    PR->>KC: POST /admin/realms/{realm}/users (enabled=false, UPDATE_PASSWORD, no credentials)
    KC-->>PR: 201 + Location
    PR->>DB: save keycloak_user_id, identity mapping, APPLIED/READY_TO_ACTIVATE
    PR->>KC: PUT /users/{id} enabled=true
    KC-->>PR: 204
    PR->>KC: PUT /users/{id}/execute-actions-email?client_id=...&redirect_uri=...&lifespan=...
    Note right of PR: body ["UPDATE_PASSWORD"]
    KC->>SMTP: send action email
    KC-->>PR: 204
    PR->>DB: record PASSWORD_SETUP_EMAIL_SENT / COMPLETED (theo thiết kế)
    PR-->>FE: 200 {status=COMPLETED/PENDING_PASSWORD_SETUP,...}

    U->>SMTP: Open email link
    U->>KC: Set new password (required action)
    KC-->>U: Redirect to redirect_uri (optional)
    U->>FE: /login -> signIn(keycloak)
    FE->>KC: OIDC Auth Code + PKCE
    KC-->>FE: code/tokens
    FE-->>U: Authenticated session
```
## 7. Phân tích bảo mật

| Chủ đề | Đánh giá | Khuyến nghị |
|---|---|---|
| Nơi lưu credential | **AS-IS/TO-BE đúng hướng:** Keycloak giữ credential; Core Banking không lưu password. | Không thêm field password vào DB/log/request/response. |
| Action token email | Token do Keycloak phát hành qua email; là secret bearer trong link. | Dùng HTTPS, lifespan ngắn, một mục đích (`UPDATE_PASSWORD`). Không log full link/token. |
| Redirect URI | Docs Keycloak: `redirect_uri` phải hợp lệ cho `clientId`. | Allowlist redirect URI cố định (vd `https://<internet-banking>/login`). Không nhận redirect_uri từ user input. |
| Client context | `client_id` gắn ngữ cảnh action. | Dùng client public đã có (`core-banking-web`) hoặc client chuyên biệt; đảm bảo redirect URI đã đăng ký. |
| Email verification | OTP đã xác minh email ở tầng ứng dụng, nhưng Keycloak user hiện tạo `emailVerified=false`. | Cân nhắc set `emailVerified=true` khi OTP verify thành công (chỉ khi chắc chắn email thuộc user). Nếu không, ghi rõ lý do. |
| Quyền admin client | `execute-actions-email` là Admin REST API nhạy cảm. | Dùng service account riêng least-privilege (realm-management role tối thiểu cần cho user management/action email; xác nhận chính xác trên 26.1.3). Không dùng admin realm master cho app runtime. |
| Brute force / abuse resend | Gửi lại action email có thể bị lạm dụng spam. | Rate limit theo requestId/email/IP/user; audit; captcha/chống abuse ở BFF nếu public resend endpoint. |
| Idempotency | Retry verify OTP có thể trigger gửi email nhiều lần. | Lưu trạng thái/idempotency key cho "password setup email sent" (hash theo requestId+action+userId+window). |
| PII/logging | Email/username là PII. | Mask email trong logs/response như hiện tại; không log OTP, token link, admin token. |
| Transport | Cần HTTPS cho Keycloak, app, redirect. | Bắt buộc TLS ở môi trường non-local; local dev chỉ theo cấu hình hiện có. |
| Session fixation / login | Login đã dùng Auth.js PKCE/state/nonce. | Giữ nguyên; sau khi đặt password, user quay lại login bình thường. |

## 8. Phân tích lỗi & xử lý

### 8.1 Ma trận lỗi

| Tình huống | AS-IS | TO-BE đề xuất | Hành vi |
|---|---|---|---|
| Tạo Keycloak user thành công, gửi execute-actions-email thất bại (SMTP/Keycloak 5xx/network) | Không có bước gửi email. | Saga đã có user+mapping+enabled có thể đang partial. | Không đánh dấu COMPLETED. Lưu trạng thái `PASSWORD_SETUP_PENDING`/`PARTIAL`. Trả lỗi retryable có mã rõ (vd `PASSWORD_SETUP_EMAIL_FAILED`). Cho phép retry verify/idempotent retry trigger. |
| 400 từ Keycloak (redirect_uri không hợp lệ, client_id sai, action không hợp lệ) | N/A | Lỗi cấu hình/tích hợp, không nên retry mù. | Log error + audit; trả 503/500 nội bộ có mã cấu hình (không lộ chi tiết nhạy cảm ra public). Alert ops. |
| 401/403 từ Keycloak admin | N/A | Thiếu quyền service account. | Fail closed; không mark completed; alert. |
| 404 user/realm | N/A | Trạng thái bất thường (user bị xóa ngoài band). | Fail closed; mark cần can thiệp hoặc cho phép recreate theo guard chặt. |
| User bấm link action token hết hạn | Không có link. | Keycloak hiển thị lỗi token hết hạn. | Cung cấp luồng "gửi lại email đặt mật khẩu" (có authz/rate limit) hoặc hỗ trợ CS. Không tự động tạo user mới. |
| User đã đặt password nhưng chưa đăng nhập | Không có password. | Hợp lệ. | Không gửi lại trừ khi user yêu cầu reset; login bình thường. |
| User đã đặt password, link cũ được click lại | N/A | Cần xác minh hành vi Keycloak 26.1.3 (có thể báo lỗi/đã hết hiệu lực/required action không còn). | Xử lý như token invalid/expired ở UX; cung cấp resend/reset path. |
| Retry verify OTP sau khi đã redeem OTP / đã tạo user | `verifyOtp` cho resume `PARTIAL/OTP_VERIFIED/COMPLETED`; OTP redeem atomic. | Phải không tạo duplicate user/mapping và không spam email vô kiểm soát. | Dùng `findKeycloakUserId` như hiện tại + bảng/flag idempotency cho action-email. Chỉ resend khi policy cho phép. |
| Gửi email nhiều lần do retry | Có thể xảy ra ở các bước khác nếu thiết kế kém. | Có thể spam user. | Idempotency key theo `requestId + PASSWORD_SETUP + keycloakUserId`; lưu `last_sent_at`, `send_count`; cooldown. |
| Email user chưa xác minh/không nhận được OTP | OTP đã là bước xác minh email. | Nếu OTP đã pass thì email đã nhận được ít nhất OTP. | Vấn đề còn lại là action email: cần kiểm tra SMTP, bounce, spam; cho resend. |
| Email không hợp lệ / không tồn tại | Register có thể gửi OTP thất bại ở notification layer (hiện chưa thấy xử lý bounce). | Action email cũng sẽ fail. | Validate format chặt; xử lý lỗi SMTP/bounce qua vận hành; không lộ thông tin tồn tại tài khoản ngoài ngữ cảnh đăng ký. |
| User yêu cầu gửi lại email đặt mật khẩu | Chưa có. | Cần endpoint mới có kiểm soát. | Chỉ cho request self-registration đã OTP_VERIFIED/COMPLETED_PENDING_PASSWORD_SETUP; rate limit; captcha optional; không tiết lộ account existence. |

### 8.2 Đề xuất trạng thái

Trạng thái hiện có liên quan: `PENDING_OTP_VERIFICATION`, `OTP_VERIFIED`, `PARTIAL`, `READY_TO_ACTIVATE` (staff flow), `COMPLETED`, `REJECTED`, `CANCELLED`.

Đề xuất tối thiểu (không phá vỡ nhiều): giữ trạng thái hiện có nhưng thêm cột/audit step cho password setup.

**Option S1 (ít thay đổi DB):**
- Thêm step records/audit events: `KEYCLOAK_USER_CREATED`, `KEYCLOAK_USER_ENABLED`, `PASSWORD_SETUP_EMAIL_REQUESTED`, `PASSWORD_SETUP_EMAIL_SENT`, `PASSWORD_SETUP_EMAIL_FAILED`.
- `COMPLETED` chỉ set khi password setup email đã gửi thành công (hoặc theo policy đã chọn).

**Option S2 (rõ hơn cho vận hành):**
- Thêm status `PENDING_PASSWORD_SETUP` hoặc `PASSWORD_SETUP_EMAIL_FAILED`.
- API response phân biệt `registrationCompleted` và `passwordSetupEmailSent`.

Khuyến nghị: **S2** nếu sản phẩm muốn UX rõ; **S1** nếu muốn giảm migration.

## 9. Idempotency, retry, observability

### 9.1 Idempotency

- Giữ idempotency hiện có của `register` và `verify-otp`.
- Thêm idempotency cho email action:
  - key nội bộ: `self-registration:{requestId}:password-setup-email:{keycloakUserId}`
  - chỉ gửi mới khi chưa có record `SENT` thành công hoặc đã quá cooldown.
  - với retry verify cùng idempotency key cũ: trả response cũ.

### 9.2 Retry

- **Retry an toàn:** `verifyOtp` đã có pattern resume cho `PARTIAL/OTP_VERIFIED` và check `findKeycloakUserId`.
- **Không retry mù** lỗi 400/invalid redirect/client/action.
- Retry được cho lỗi mạng/5xx/SMTP tạm thời với backoff.
- Nếu dùng outbox/job: job gửi email action có retry + dead-letter/alert.

### 9.3 Observability

- Audit events: requestId, keycloakUserId (UUID), action, result, error code (không có token/link).
- Metrics: count success/failure/latency cho `execute-actions-email`.
- Log có `correlationId`, `requestId`, `status`, `errorCode`.

## 10. Đề xuất thay đổi (nếu triển khai)

### 10.1 Backend

| File/Class | Thay đổi đề xuất |
|---|---|
| `.../application/SelfRegistrationService.java` | Thêm bước trigger password setup sau create/enable user; quản lý trạng thái/idempotency; xử lý lỗi tách biệt khỏi OTP verify; cập nhật response semantics. |
| `.../application/port/out/UserProvisioningKeycloakClient.java` | Thêm method `sendPasswordSetupActionEmail(UUID keycloakUserId, PasswordSetupEmailCommand command)` hoặc generic `executeActionsEmail(...)`. |
| `.../integration/OidcUserProvisioningKeycloakClient.java` | Implement `PUT /admin/realms/{realm}/users/{id}/execute-actions-email?client_id&lifespan&redirect_uri` body `["UPDATE_PASSWORD"]`; map lỗi 400/401/403/404/5xx. |
| `.../integration/StubUserProvisioningKeycloakClient.java` | Implement method mới (throw not configured). |
| `.../application/port/out/SelfRegistrationRepository.java` + JDBC impl | Lưu marker/idempotency/status cho password setup email. |
| DB migration (`identity-provisioner` Flyway, nếu chọn S2) | Thêm cột/status/step table cho password setup. |
| `.../domain/OtpVerificationResponse.java` (hoặc response mới) | Thêm field `passwordSetupEmailSent`/`nextAction`/status rõ hơn. |
| `.../config/UserProvisioningProperties.java` + `application.yml` | Thêm config: `password-setup.client-id`, `password-setup.redirect-uri`, `password-setup.lifespan-seconds`, `password-setup.enabled`. |
| `.../web/SelfRegistrationController.java` | Không bắt buộc cho MVP; thêm endpoint resend nếu cần. |

### 10.2 Frontend

| File | Thay đổi đề xuất |
|---|---|
| `frontend/apps/internet-banking/src/app/register/complete/page.tsx` | Đổi nội dung theo thực tế: “Chúng tôi đã gửi email đặt mật khẩu…” / “Kiểm tra email để đặt mật khẩu”. |
| `frontend/apps/internet-banking/src/components/otp-verify-form.tsx` | Hiển thị trạng thái dựa trên response (`passwordSetupEmailSent`). |
| `frontend/apps/internet-banking/src/lib/api-error.ts` | Map mã lỗi mới (`PASSWORD_SETUP_EMAIL_FAILED`, `PASSWORD_SETUP_EMAIL_RATE_LIMITED`, ...). |
| `.../app/api/register/resend-password-setup/route.ts` (tùy chọn) | Proxy endpoint resend có kiểm soát. |

### 10.3 Keycloak / cấu hình môi trường

| Cấu hình | Thay đổi đề xuất |
|---|---|
| Realm SMTP (`smtpServer`) | Cấu hình SMTP thật/dev mailhog cho realm `core-banking`. |
| `core-banking-web` client redirect URIs | Đảm bảo có redirect URI cho trang sau khi set password (vd `/login`, `/register/password-set`). |
| Admin client cho identity-provisioner | Có quyền quản lý user và gọi execute-actions-email (least privilege). |
| Realm email theme/templates | Kiểm tra template execute actions/password update hiển thị đúng thương hiệu/ngôn ngữ. |
| `resetPasswordAllowed` | Có thể bật cho forgot-password tự phục vụ (liên quan nhưng khác use case first-time setup). |

## 11. Test cases đề xuất

### 11.1 Unit/service

1. Verify OTP happy path: OTP hợp lệ -> tạo user -> enable -> execute-actions-email -> status/response đúng.
2. OTP invalid/expired/max attempts (regression hiện có).
3. Keycloak create user conflict -> `PARTIAL` + lỗi đúng.
4. Enable user fail -> không COMPLETED, retry được.
5. Execute-actions-email fail 5xx -> `PASSWORD_SETUP_EMAIL_FAILED`/`PARTIAL`, không báo hoàn tất sai.
6. Execute-actions-email fail 400 (bad redirect/client) -> lỗi cấu hình, không retry tự động.
7. Retry verify OTP sau khi user đã tạo nhưng email setup chưa gửi -> không tạo user trùng, gửi lại theo policy idempotent.
8. Duplicate verify request cùng idempotency key -> trả response cũ, không gửi email thêm.

### 11.2 Integration (Keycloak mock / testcontainer)

1. `OidcUserProvisioningKeycloakClient` gọi đúng endpoint/method/body/query params.
2. Mapping lỗi HTTP Keycloak sang `ProvisioningKeycloakException` có code phù hợp.
3. Realm/users không tồn tại -> 404 handling.

### 11.3 E2E (local/staging)

1. Register -> nhận OTP -> verify -> nhận email đặt mật khẩu -> đặt password -> login thành công vào Internet Banking.
2. Link hết hạn -> hiển thị lỗi Keycloak đúng -> resend (nếu có) -> đặt password thành công.
3. User mở link lần 2 sau khi đã đặt password -> hành vi được ghi nhận và UX hướng dẫn login/reset.
4. SMTP down lúc verify -> user không bị báo "đã sẵn sàng" sai; ops có log/audit; retry phục hồi.
5. Không có password lưu ở DB provisioner/identity-service; chỉ Keycloak có credential.

## 12. Kết luận

- **Bằng chứng code hiện tại** cho thấy hệ thống đã có nền tảng self-registration + OTP + tạo Keycloak user disabled/UPDATE_PASSWORD, nhưng **chưa hoàn tất bước thiết lập mật khẩu đầu tiên**.
- **Phương án phù hợp nhất với Keycloak 26.1.3 và nguyên tắc hiện có** là dùng `execute-actions-email` với action `UPDATE_PASSWORD`, để Keycloak phát hành action link và quản lý credential.
- Cần chốt các điểm runtime/config (SMTP, redirect URI, lifespan, quyền admin client, hành vi khi user chưa có password) bằng thử nghiệm trên môi trường Keycloak 26.1.3 trước khi implement.
