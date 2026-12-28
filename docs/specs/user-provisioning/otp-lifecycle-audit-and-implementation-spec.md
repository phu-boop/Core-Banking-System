# OTP Lifecycle — Audit & Implementation Spec (User Provisioning / Self-registration)

**Trạng thái:** AUDIT & DESIGN (read-only) — chờ owner approve trước khi implement.
**Baseline audit:** branch `modernize/java-20261222124829`, HEAD `38c9ff4` ("fix(registration): strengthen OTP validation and party creation guards"), kèm các sửa đổi chưa commit trong `SelfRegistrationService.java`, `SelfRegistrationRepository.java` (port), `UserProvisioningRepository.java` (port), `JdbcSelfRegistrationRepository.java`, `JdbcUserProvisioningRepository.java`, `SelfRegistrationEndpointIntegrationTests.java`. Mọi trích dẫn dưới đây lấy từ working tree tại thời điểm audit; spec giả định các sửa đổi này được commit nguyên trạng trước khi triển khai các phase mới.
**Phạm vi:** OTP email cho self-registration (`/v1/user-provisioning/self-registration`) trong `identity-provisioner` + `notification-service` + frontend internet-banking; đối chiếu với luồng staff `/internal/v1/user-provisioning` khi cần.
**Nguồn bằng chứng tổng hợp:** `.agents/tasks/otp-lifecycle-audit-evidence.md` (file:line chi tiết).

Quy ước: **AS-IS** = implementation hiện tại; **GAP** = thiếu/không an toàn; **TO-BE** = thiết kế đề xuất. Không có trích dẫn file:line = không kết luận.

---

## 1. Executive Summary

Vòng đời OTP hiện tại **hoạt động end-to-end** ở mức demo đúng nghiệp vụ: register public (permitAll) tạo row `SELF_REGISTRATION` status `PENDING_OTP_VERIFICATION` cùng cột OTP salt+SHA-256 (`SelfRegistrationService.java:82-176`), publish event Kafka plaintext OTP (`KafkaRegistrationOtpPublisher.java`), notification-service claim idempotent, lưu `otp_tokens` với `plaintext_otp_temp` (V7), enqueue EMAIL qua outbox chung, SMTP adapter gửi HTML tiếng Việt rồi xóa plaintext khi thành công (`SmtpEmailDeliveryAdapter.java:65-104`); verify redeem-once bằng guarded UPDATE (`JdbcSelfRegistrationRepository.java:117-127`) + so sánh constant-time (`MessageDigest.isEqual`, `SelfRegistrationService.java:252-258`), sau đó chạy saga Party → Keycloak user disabled → mapping `user_identity` → enable user (`runApplySaga`/`activateUser`, cùng file).

Tuy nhiên audit xác định **25 finding** (4 CRITICAL/HIGH về security-ops, 6 HIGH về correctness/abuse) mà nhóm chính là: (1) OTP plaintext đi qua Kafka và nằm lại vô thời hạn trong `plaintext_otp_temp` trên các nhánh FAILED/EXPIRED; (2) verify không có transaction/row-lock và attempt-count đọc lại phi atomic; (3) rate-limit tính toán bucket sai mô hình (cho phép ~2× hạn mức), các env key không được wire, và counter rollback cùng transaction register nên request fail không tốn budget; (4) check-then-insert username/email đua với unique index toàn-bảng khiến race trả 500 và các row `PENDING_OTP_VERIFICATION` bỏ hoang **chiếm chỗ vĩnh viễn** username/email; (5) không có resend OTP, không có status endpoint; (6) verify trên request `COMPLETED` replay cho **bất kỳ** Idempotency-Key mới mà không cần OTP — lộ username/masked-email cho ai biết requestId.

TO-BE giữ nguyên kiến trúc (cột OTP trên row request, Kafka topic hiện có, outbox/notification đã có), bổ sung: state OTP tách bạch rõ bằng cột dẫn xuất + cột `otp_status`; endpoint `resend-otp` và `status`; verify trong `@Transactional` + `FOR UPDATE` + `RETURNING`; rate-limit fixed-window nhất quán + ghi bằng `REQUIRES_NEW`; bắt `DataIntegrityViolationException` → 409 enumeration-safe; registration expiry + tombstone để giải phóng username/email; transactional outbox cho event OTP và mã hóa AES-GCM OTP trong transit; mapping-conflict detect tái dùng `ensureIdentityMapping`; audit action values cho self-registration; notification mail fail-fast và mock không còn báo DELIVERED giả; bộ test đầy đủ cả hai service (hiện notification-service có **0** test OTP/email).

Roadmap đề xuất 6 phase, MUST-HAVE dồn vào Phase 1–4.

---

## 2. System Architecture AS-IS

```
[Browser] internet-banking (Next.js 16)
  POST /api/register                (BFF passthrough, Idempotency-Key forward)
  POST /api/register/{id}/verify
        │  (no auth token; base = IDENTITY_PROVISIONER_API_BASE_URL)
        ▼
[identity-provisioner :8084]  permitAll paths: /v1/user-provisioning/self-registration(+/verify-otp)
  SelfRegistrationController → SelfRegistrationService (@Transactional register; verify KHÔNG @Transactional)
     ├─ port SelfRegistrationRepository → JdbcSelfRegistrationRepository (identity_schema)
     ├─ port UserProvisioningRepository → JdbcUserProvisioningRepository (chia sẻ với staff flow)
     ├─ port UserProvisioningPartyClient → Oidc/Stub (conditional theo PROVISIONER_UP_PARTY_CLIENT_ENABLED)
     ├─ port UserProvisioningKeycloakClient → Oidc/Stub (theo PROVISIONER_UP_KEYCLOAK_ADMIN_ENABLED)
     └─ port RegistrationOtpPublisher → KafkaRegistrationOtpPublisher | StubRegistrationOtpPublisher
                  │ Kafka topic banking.user-registration.otp.v1 (key=requestId)
                  ▼
[notification-service :8088]
  UserRegistrationOtpEventListener → OtpNotificationService (@Transactional)
     ├─ JdbcOtpTokenRepository: processed_events claim (consumer "user-registration-otp-listener"),
     │   otp_tokens INSERT (plaintext_otp_temp), notifications EMAIL 'registration-otp:{requestId}',
     │   link token→notification, NotificationService.deliver → enqueueDelivery (outbox PENDING)
  NotificationDeliveryDispatcher (@Scheduled 1s; FOR UPDATE SKIP LOCKED; lease 120s)
     └─ NotificationDeliveryPort: SmtpEmailDeliveryAdapter (@Primary khi notification.mail.enabled=true)
        → JavaMailSender (spring.mail.*; Mailpit local 1025) → clearPlaintextOtp khi thành công
DLT: mỗi topic có DLT riêng `<topic>.DLT` (NotificationKafkaConfiguration), retry 9 lần backoff mũ.
```

- Security chain: permitAll đúng 2 path self-registration (`ProvisionerSecurityConfiguration.java:51-55`), còn lại JWT resource server.
- Error plumbing: `ProvisioningException(status, code)` → `ProvisioningExceptionHandler` → RFC 9457 problem+json với `code/correlationId/traceId/retryable` (retryable=true chỉ khi 503); fallback `BankingProblemAdvice` (400 `COMMON.VALIDATION_FAILED`, 500 `COMMON.INTERNAL_ERROR`).
- Frontend: `/register`, `/register/verify`, `/register/complete` không gọi `auth()`; toast Sonner với fallback theo `problem.code`; không có resend/status nào (bằng chứng mục 6, 11).

## 3. Existing OTP Implementation (chi tiết AS-IS)

### 3.1 Register — `SelfRegistrationService.register` (`@Transactional`)
- Validate (`:483-549`): requestType ∈ {NEW_CUSTOMER, LINK_EXISTING_PARTY}; username regex `[a-zA-Z0-9._\-]{1,80}`; email chỉ kiểm tra chứa `@` + ≤320; tên ≤120; DOB `yyyy-MM-dd`, 15 ≤ age ≤ 120 (dẫn Thông tư 17/2024/TT-NHNN); `nationalIdHash` hex 32–128 tùy chọn; LINK bắt buộc `partyId` UUID. `displayName`/`note` không validate độ dài nghiệp vụ.
- Idempotency actor = **client IP** (`X-Forwarded-For` đầu chuỗi, spoofable — `SelfRegistrationController.java:70-75`), operation `SELF_REGISTRATION`; replay cùng key → response lưu; khác hash payload → 409 `IDEMPOTENCY_CONFLICT`.
- Rate limit (`:102-107`): ghi attempt rồi đếm; `> 5` → 429 `REGISTRATION.RATE_LIMITED`. Xem GAP F-05/F-06.
- Duplicate (`:109-118`): `findByUsername`/`findByEmail` (SQL `WHERE lower(...)`, `JdbcUserProvisioningRepository.java:~92-110`) → 409 `REGISTRATION.DUPLICATE` với detail **khác nhau theo trường**. GAP F-07/F-08.
- Row mới: `request_type='SELF_REGISTRATION'`, status `PENDING_OTP_VERIFICATION`, branch = `SELF_REGISTRATION_DEFAULT_BRANCH_ID` (503 `CONFIGURATION_MISSING` nếu thiếu — `requireDefaultBranchId :553-563`), `kyc_reference='SELF_REGISTRATION_PENDING_REVIEW'`, `customer_request_reference=requestId.toString()`, initiator = SYSTEM constants, payloadHash SHA-256(json body).
- OTP: `generateOtp() = 100000 + SecureRandom().nextInt(900000)` (~19.9 bit, 6 chữ số — `:388-392`); salt = UUID hex; `hashOtp = SHA-256(salt+":"+code)` hex (`:394-404`); TTL 15 phút; `storeOtp` UPDATE ghi `otp_code_hash/otp_salt/otp_expires_at`, reset `otp_attempt_count=0`.
- Thứ tự ghi: idempotency record **trước** publish Kafka (comment chống gửi mail cho request bị rollback), publish vẫn **nằm trong transaction** — comment tự đánh dấu PRODUCTION-GAP outbox (`:163-172`).

### 3.2 Verify — `SelfRegistrationService.verifyOtp` (KHÔNG `@Transactional`)
Javadoc khai báo chủ ý dùng guarded-SQL thay row lock. Luồng: format `\d{6}` → 400; idempotency actor=`requestId.toString()` operation `SELF_REGISTRATION_VERIFY`; `findById(requestId,false)` (không `FOR UPDATE` — `:203`); status gate: fresh/resume ∈ {`PENDING_OTP_VERIFICATION`,`PARTIAL`,`OTP_VERIFIED`}; `COMPLETED` → replay response thành công **không cần OTP** (`:210-220`); `REJECTED`/`CANCELLED` → 409 `REQUEST_STATUS_INVALID`. Fresh path: hết hạn → set `REJECTED` + 422 `REGISTRATION.OTP_EXPIRED`; `incrementOtpAttemptCount` (UPDATE rồi SELECT — đọc lại không atomic) vượt 5 → `REJECTED` + 422 `OTP_MAX_ATTEMPTS`; hash compare `MessageDigest.isEqual`; `markOtpRedeemed` (`WHERE otp_redeemed_at IS NULL`, trả false nếu đã redeemed → 409) rồi status `OTP_VERIFIED`. Resume path (đã redeemed, do saga fail trước đó) bỏ qua kiểm tra OTP và chạy lại saga với cùng OTP đã xác thực.
- Saga (`runApplySaga :289-353`): Party bước rẽ theo **trạng thái persisted** (`party_id == null && party_data_json != null`) → `createParty(requestId, branchId, partyInfo, correlationId)` (client idempotent theo requestId); sai `ProvisioningException` → status `PARTIAL` + rethrow code client (`PARTY_CLIENT_NOT_CONFIGURED`, `PARTY_SERVICE_UNAVAILABLE`, `INVALID_PARTY`); khác → `PARTIAL` + 503 `INTERNAL.DEPENDENCY_UNAVAILABLE`; thiếu party ở nhánh LINK → `REJECTED` + 422 `PARTY_REQUIRED`. Keycloak bước tái dùng `findKeycloakUserId` khi có; ngược lại `createDisabledUser(...)` rồi `setKeycloakUserId` (guarded `WHERE keycloak_user_id IS NULL`); lỗi → `PARTIAL` + 503. Mapping bước: `insertIdentityMapping ... ON CONFLICT (issuer,subject) DO NOTHING` — **không đọc lại owner** (GAP F-12). Kết thúc saga: `recordApplied` → `READY_TO_ACTIVATE`. `activateUser` (`:355-383`): inspect/enable Keycloak, lỗi → 503 fail-closed giữ `READY_TO_ACTIVATE`; thành công → `recordActivated(...,"SELF_REGISTRATION_OTP_VERIFIED")` → `COMPLETED`. Không kiểm tra `passwordUpdateRequired`/already-enabled như staff activate (`UserProvisioningService.java:345-...`).
- Self-registration **không** ghi `user_provisioning_step` hay `user_provisioning_audit` (GAP F-13).

### 3.3 Notification-side
- Event record `UserRegistrationOtpEvent{eventId,eventType,schemaVersion=1,occurredAt,requestId,recipientEmail,otpCode,expiresAt,correlationId}`; javadoc PRODUCTION-GAP plaintext OTP.
- Listener `@KafkaListener("${notification.registration-otp.kafka.topic:banking.user-registration.otp.v1}")`; parse fail → `IllegalArgumentException` (not-retryable → DLT).
- `OtpNotificationService.recordAndSendOtp` (`@Transactional`): validate (từ chối event đã hết hạn tại consumer — GAP F-17); claim `processed_events(eventId,"user-registration-otp-listener")`; hash OTP lần nữa bằng salt riêng (bảo vệ song song); `insertOtpToken(..., event.otpCode(), ...)` — lưu `plaintext_otp_temp`; notification key `registration-otp:{requestId}` (SELECT-then-INSERT, không unique cứng — chỉ `notifications.notification_key UNIQUE`); link token; `deliver(notificationId)` → outbox.
- Outbox & adapter: chi tiết bằng chứng mục C11/C10 của file evidence; điểm chính: dispatcher claim 1 row/poll 1s, lease 120s, `FOR UPDATE OF o SKIP LOCKED`; SMTP adapter fail-closed các nhánh `OTP_TOKEN_NOT_FOUND/OTP_TOKEN_EXPIRED/OTP_PLAINTEXT_CLEARED/SMTP_SEND_FAILED` — nhưng **chỉ clear plaintext khi thành công** (GAP F-04); khi `notification.mail.enabled=false`, `MockNotificationDeliveryAdapter` trả DELIVERED `mock-{id}` cho EMAIL REGISTRATION_OTP → báo thành công giả (GAP F-14).

### 3.4 Config & env hiện có
- Provisioner (`application.yml:64-72`): `provisioner.registration-otp.kafka.enabled/topic`; `provisioner.self-registration.default-branch-id`, `rate-limit.max-attempts`, `rate-limit.window-minutes` — hai key rate-limit **không bean nào đọc**; constants cứng 5/15 trong service (`SelfRegistrationService.java:48-49`) (GAP F-20).
- Notification: `spring.mail.host=${SMTP_HOST:}` (rỗng mặc định), `notification.mail.enabled=${NOTIFICATION_MAIL_ENABLED:${SMTP_ENABLED:false}}`; chỉ profile `local` (`application-local.yml`) set host 1025 + enabled true; **không launcher/Dockerfile/k8s manifest nào kích hoạt profile local cho notification-service**; `.env.example` của service có set đủ `NOTIFICATION_MAIL_ENABLED/SMTP_HOST/SMTP_PORT`.
- `.env.example` provisioner **thiếu** `SELF_REGISTRATION_DEFAULT_BRANCH_ID` (và rate-limit keys) — môi trường mặc định trả 503 `CONFIGURATION_MISSING`.

### 3.5 Test hiện có
- Provisioner: `SelfRegistrationEndpointIntegrationTests` (working tree, 3 test: happy-path + same-key replay; sai OTP không tạo Keycloak/mapping; Party fail → `PARTIAL` + retry bằng key mới hoàn tất, Keycloak tạo đúng 1 lần). `ProvisioningEndpointIntegrationTests` staged migration `.target("4")` rồi assert version cuối `"19"`.
- Notification-service: **không có bất kỳ test** OTP/email (grep toàn `src/test`). Chi tiết GAP F-15.

## 4. Findings & Security Risks

Đánh giá severity theo tác động bảo mật/tính đúng đắn/tính khả dụng. Mỗi finding có bằng chứng file:line (xem evidence chi tiết).

| # | Severity | Finding (AS-IS) | Bằng chứng |
|---|---|---|---|
| F-01 | HIGH (UX/availability) | Không có endpoint/UX resend OTP; email không đến hoặc OTP hết hạn → buộc đăng ký mới, đụng uniqueness của row cũ bị bỏ hoang | grep `resend` trống; `otp-verify-form.tsx` chỉ ghi chú "liên hệ ngân hàng" (`:96-99`) |
| F-02 | MEDIUM | Không có endpoint GET status self-registration; UI không phân biệt PENDING/PARTIAL/REJECTED | `SelfRegistrationController` chỉ POST; không route BFF nào polling |
| F-03 | HIGH (concurrency) | verify-otp không `@Transactional`, không `FOR UPDATE`; `incrementOtpAttemptCount` = UPDATE rồi SELECT (đọc lại không per-caller) → hai verify đồng thời có thể cùng thấy count giống nhau; an toàn cuối cùng chỉ nhờ redeem-once UPDATE | `SelfRegistrationService.java:185-283` (javadoc chủ ý), `JdbcSelfRegistrationRepository.java:103-115`; staff flow lock `findById(requestId,true)` ở decide/activate |
| F-04 | CRITICAL (security) | Plaintext OTP: (a) trong Kafka event + DLT tương ứng (retention broker); (b) trong `otp_tokens.plaintext_otp_temp` và **không bao giờ được clear trên nhánh FAILED/EXPIRED** (`OTP_TOKEN_EXPIRED`, `SMTP_SEND_FAILED`, `OTP_PLAINTEXT_CLEARED`); không có job TTL dọn plaintext | `KafkaRegistrationOtpPublisher.java`, `UserRegistrationOtpEvent.java` (PRODUCTION-GAP), V7 DDL, `SmtpEmailDeliveryAdapter.java:65-104` |
| F-05 | HIGH (abuse) | Rate-limit: ghi theo bucket epoch-căn lề 15 phút nhưng đếm theo cutoff rolling `now-15m` trên `window_start` → tối đa 2 bucket tính vào một check (~2× hạn mức); reset cứng ở biên bucket; hai lần `Instant.now()` riêng biệt có thể lệch biên | `JdbcSelfRegistrationRepository.java:50-71` |
| F-06 | HIGH (abuse) | Counter rate-limit + idempotency ghi trong cùng transaction register → request fail/rollback **không tiêu tốn budget**; kẻ tấn công dồn request fail để duy trì cửa sổ sạch | cùng transaction `@Transactional register`; bằng chứng thứ tự các lệnh trong `SelfRegistrationService.java:92-118` |
| F-07 | HIGH (availability/enumeration) | Check-then-insert username/email: race thua unique index `upr_username_lower_idx/upr_email_lower_idx` (áp dụng cho **mọi** row mọi status) → `DataIntegrityViolationException` → 500 `COMMON.INTERNAL_ERROR`; row PENDING bỏ hoang giữ username/email **vĩnh viễn** (không TTL/reaper) | `SelfRegistrationService.java:109-118`, V14 indexes; không có cột expires trên request row |
| F-08 | MEDIUM (enumeration) | 409 duplicate tách detail theo trường ("Username is already registered" vs "Email..."), không timing normalization — ngược khuyến nghị OWASP "Return a consistent message" | OWASP Forgot Password Cheat Sheet (trích dẫn mục 14) |
| F-09 | HIGH (abuse) | Actor idempotency register = IP từ `X-Forwarded-For` tin tưởng tuyệt đối; actor verify = `requestId` (không phải client identity) → chia nhỏ/giả mạo được cả idempotency lẫn rate-limit bucket | `SelfRegistrationController.java:70-85`; `SelfRegistrationService.java:92-100,194-199` |
| F-10 | MEDIUM (info disclosure) | Verify trên row `COMPLETED`: trả response COMPLETED kèm username + maskedEmail cho **Idempotency-Key bất kỳ**, không cần OTP; `REJECTED` luôn trả cùng 409 — requestId (UUID) là "khóa" duy nhất | `SelfRegistrationService.java:210-226`; response record `OtpVerificationResponse` |
| F-11 | MEDIUM | Entropy OTP 6 chữ số (~10^6) — đạt "strict attempt limits + single use" nhưng thấp hơn khuyến nghị OWASP "8-digit or longer" khi usability cho phép | `generateOtp` `:388-392`; OWASP MFA Cheat Sheet (mục 14) |
| F-12 | HIGH (correctness) | Mapping conflict bị nuốt: `insertIdentityMapping ... DO NOTHING` không đọc owner — nếu `(issuer,subject)` đã có chủ khác, registration vẫn `COMPLETED` nhưng `target_user_id` không sở hữu mapping nào. Staff flow có `ensureIdentityMapping` + 409 `MAPPING_CONFLICT` | `JdbcSelfRegistrationRepository.java:130-138`; `JdbcUserProvisioningRepository.ensureIdentityMapping`; `UserProvisioningService.java:515-524` |
| F-13 | MEDIUM (ops/forensics) | Không có step row & audit row cho self-registration; CHECK `user_provisioning_audit.action` cũng không có giá trị self-reg → không có trace chuyển trạng thái nào ngoài cột status | grep upsertStep/insertAudit không có call site trong `SelfRegistrationService`; V14 action CHECK |
| F-14 | HIGH (ops false-positive) | Mail mặc định tắt (`SMTP_HOST` rỗng, enabled=false trừ profile local/`.env`); khi tắt, EMAIL REGISTRATION_OTP đi qua mock → DELIVERED giả, plaintext không clear — quan sát không phân biệt gửi thật (chỉ khác provider prefix `smtp-`/`mock-`) | `application.yml:32-42,70`; `application-local.yml`; `MockNotificationDeliveryAdapter` |
| F-15 | MEDIUM (test debt) | Notification-service: 0 test cho `OtpNotificationService`, `JdbcOtpTokenRepository`, listener, SMTP adapter, key `registration-otp:{requestId}`; provisioner thiếu test expired→REJECTED, max-attempts, redeemed-replay, unique-race, rate-limit 429 | evidence F18; grep `src/test` |
| F-16 | MEDIUM (reliability) | Publish Kafka trong transaction + fire-and-forget (`kafkaTemplate.send` không chờ future) — mất event im lặng khi broker fail sau commit; comment PRODUCTION-GAP tự ghi nhận | `KafkaRegistrationOtpPublisher.java`; `SelfRegistrationService.java:168-172` |
| F-17 | MEDIUM | Consumer bỏ event đã hết hạn trong `validate` → sau khi retry Kafka/DLT cạn, email không bao giờ đến và không dấu vết nghiệp vụ | `OtpNotificationService.validate` (từ chối expired event) |
| F-18 | HIGH (log security) | Stub publisher log WARN chứa **OTP plaintext + email** khi Kafka disabled | `StubRegistrationOtpPublisher.java:24` |
| F-19 | LOW (PII log) | SMTP fail log ERROR kèm recipient email | `SmtpEmailDeliveryAdapter.java` (nhánh catch) |
| F-20 | LOW (config hygiene) | `SELF_REGISTRATION_RATE_LIMIT_MAX/_WINDOW_MINUTES` không được wire; constants trùng lặp với yml defaults | mục 3.4 |
| F-21 | MEDIUM | Row request không có hạn đăng ký: `PENDING_OTP_VERIFICATION/PARTIAL` tồn tại vô hạn (không reaper) — cộng hưởng F-07 | schema V14/V17 |
| F-22 | LOW | Idempotency actor verify = requestId chuỗi — replay key không gắn với client ổn định | mục F-09 bằng chứng |
| F-23 | LOW (frontend) | Không validate tuổi/định dạng DOB client-side (server đã chặn); masked email truyền qua URL query (`/register/verify?...&email=`) — giảm nhẹ privacy | `registration-form.tsx:60-80`; `verify/page.tsx` |
| F-24 | MEDIUM (audit provenance) | Quyền INSERT `user_identity` cho provisioner đến từ migration retail-seed (V9), table-wide — self-registration đang "mượn" grant của seed | V9 grant; không migration riêng cho self-reg mapping |
| F-25 | LOW | Email template HTML tự chứa OTP + giờ hết hạn — không thêm context requestId; không link, tránh phishing-link — chấp nhận được, ghi nhận để chuẩn hóa template ở Phase 4 | `buildOtpEmailHtml:117-135` |

Tuyên bố rõ: các biện pháp hiện có (SecureRandom, salt+SHA-256, redeem-once, TTL 15 phút, cap 5 lần, constant-time compare, rate-limit IP thô, correlationId/traceId) **không đủ** để tuyên bố tuân thủ OWASP/NIST; các trích dẫn quy chiếu cụ thể ở mục 14.

## 5. Gap Analysis (AS-IS → cần gì)

| Chủ đề | AS-IS | GAP | TO-BE tóm tắt |
|---|---|---|---|
| Resend OTP | Không tồn tại | toàn bộ hành vi resend | `POST /{requestId}/resend-otp` + cooldown + cap + supersede OTP cũ (mục 7) |
| Trạng thái OTP | Suy ra từ cột (`otp_expires_at`, `otp_redeemed_at`, `otp_attempt_count`) | không tường minh, khó báo cáo | cột `otp_status` + chuyển đổi rõ (mục 6) |
| Trạng thái Registration | `PENDING_OTP_VERIFICATION/OTP_VERIFIED/PARTIAL/READY_TO_ACTIVATE/COMPLETED/REJECTED/CANCELLED` (V17/V19 CHECK) | thiếu `EXPIRED`; không có reaper | thêm `EXPIRED` + transition table + reaper tombstone (mục 10, 12) |
| Verify atomicity | guarded redeem + không tx/lock | attempt-count race; saga ngoài tx | `@Transactional` + `findById(requestId,true)` + `UPDATE ... RETURNING` (mục 6.3) |
| Rate limit | bucket lệch mô hình, trong tx register | 2× allowance; không tốn budget khi fail | fixed-window nhất quán + `REQUIRES_NEW` + multi-key (IP, email, requestId) + wire config (mục 8) |
| Duplicate username/email | check-then-insert | race 500; reservation vĩnh viễn | catch `DataIntegrityViolationException` → 409 chung + expiry tombstone (mục 10, 12) |
| Enumeration | detail khác nhau theo trường | rò username/email | một message 409 chung; giữ code `REGISTRATION.DUPLICATE` (mục 11, 14) |
| Replay trên COMPLETED | trả COMPLETED với key bất kỳ | lộ username/maskedEmail không cần OTP | chỉ replay khi Idempotency-Key khớp bản ghi đã lưu; key mới trên terminal → 409 generic (mục 6.4) |
| Transit/storage OTP | plaintext Kafka + temp column | plaintext lan tràn | AES-256-GCM trong event; decrypt chỉ trong SMTP adapter; clear mọi nhánh kết thúc; cleanup job (mục 9, 14) |
| Outbox publish | publish trong tx, fire-and-forget | mất event | bảng outbox provisioner + scheduled publisher (giữ Kafka) (mục 9) |
| Mapping conflict | DO NOTHING | mất quyền sở hữu | tái dùng `ensureIdentityMapping` + 409 `REGISTRATION.MAPPING_CONFLICT` (mục 6.3) |
| Steps/audit self-reg | không ghi | forensics/resume yếu | ghi step + audit; mở rộng action CHECK (mục 12) |
| Mail enablement | enabled theo profile/env; mock DELIVERED | false-positive vận hành | fail-fast khi enabled mà thiếu SMTP_HOST; mock đánh FAILED `MOCK_MAIL_DISABLED` cho EMAIL (mục 9) |
| Tests | 3 happy/staff-adjacent; 0 notification | ma trận rủi ro | bộ test mục 15 |

## 6. OTP Lifecycle Design

### 6.1 Trạng thái OTP (tách khỏi registration status)
OTP là "authenticator" một lần gắn với request; trạng thái OTP được lưu **trên chính row request** để giữ kiến trúc hiện tại (không thêm bảng OTP phía provisioner). Cột mới `otp_status VARCHAR(16) NOT NULL DEFAULT 'PENDING'` CHECK ∈ {`PENDING`,`VERIFIED`,`EXPIRED`,`LOCKED`,`SUPERSEDED`,`DELIVERY_FAILED`} + cột phụ trợ `otp_resent_count INTEGER NOT NULL DEFAULT 0`, `otp_resent_at TIMESTAMPTZ`, `otp_last_delivery_failed_at TIMESTAMPTZ`.

Định nghĩa ngữ nghĩa (mapping từ cột hiện có sang trạng thái):
- `PENDING`: tồn tại OTP chưa redeemed, chưa hết hạn, attempt < cap.
- `VERIFIED`: `otp_redeemed_at IS NOT NULL` (đã tiêu thụ đúng một lần).
- `EXPIRED`: `otp_expires_at <= now()` và chưa redeemed.
- `LOCKED`: `otp_attempt_count >= MAX_OTP_ATTEMPTS` (chưa redeemed) — thay vì hiện tại set registration `REJECTED` ngay (xem 6.4: registration đi `REJECTED` với reason OTP_LOCKED, otp_status=LOCKED).
- `SUPERSEDED`: một OTP mới hơn đã ghi đè (resend) — row chỉ giữ hash mới; trạng thái SUPERSEDED ghi nhận qua `otp_resent_count` tăng và (audit action `OTP_RESENT`), không cần giữ hash cũ.
- `DELIVERY_FAILED`: thông tin từ notification-service (không đồng bộ ngược về provisioner trong phase này — xem Open Question Q3); tạm chỉ là trạng thái quan sát phía notification (`otp_tokens` rows + attempts FAILED). Không đưa vào CHECK provisioner ở Phase 1 để tránh giả trạng thái không có nguồn sự kiện; đưa vào dự phòng khi có callback/status sync.

Quy tắc bất biến: `otp_status='VERIFIED'` ⟺ `otp_redeemed_at IS NOT NULL`; `otp_status IN ('EXPIRED','LOCKED','SUPERSEDED')` ⟹ `otp_redeemed_at IS NULL`; mỗi lần resend đặt lại `otp_expires_at`, `otp_attempt_count=0`, `otp_redeemed_at=NULL`, hash/salt mới, `otp_status='PENDING'`.

### 6.2 TTL & nhất quán hạn
- OTP TTL giữ 15 phút (hằng số từ config `provisioner.self-registration.otp.ttl-minutes`, wire env `SELF_REGISTRATION_OTP_TTL_MINUTES`, default 15).
- Registration deadline mới: cột `registration_expires_at TIMESTAMPTZ NOT NULL DEFAULT (now() + interval '30 minutes')` — dài hơn OTP để mọi nhánh OTP đều được covered; scheduler/trigger lazy đánh `EXPIRED` (mục 10). OTP TTL ≤ registration TTL luôn (assert khi đọc config).
- Hiệu lực verify bắt buộc cả hai đồng thời: chưa redeemed OTP **và** registration chưa `EXPIRED/REJECTED/COMPLETED/...`.

### 6.3 Verify atomic (TO-BE core)
1. `verifyOtp` chuyển thành `@Transactional`; mở đầu `repository.findById(requestId, true)` (row lock như staff decide/activate — `JdbcUserProvisioningRepository` đã hỗ trợ).
2. `incrementOtpAttemptCount` đổi thành một câu duy nhất: `UPDATE ... SET otp_attempt_count = otp_attempt_count + 1 WHERE request_id=? RETURNING otp_attempt_count` (Postgres) — loại race đọc-lại.
3. Redeem giữ guarded UPDATE hiện tại làm lớp phòng thủ thứ hai trong cùng tx (idempotent lock).
4. Saga vẫn chạy trong tx này; mỗi bước trước khi gọi dependency ngoài ghi **step row** (`PARTY_CREATED`, `KEYCLOAK_USER_CREATED`, `IDENTITY_MAPPING_CREATED`) theo mô hình staff để resume/forensics; mapping dùng `ensureIdentityMapping` (đổi port call) và mismatch owner → status `PARTIAL` + 409 `REGISTRATION.MAPPING_CONFLICT` (không `COMPLETED` giả như AS-IS F-12).
5. Activate bổ sung precondition như staff: user tồn tại, đang disabled, `UPDATE_PASSWORD` còn — vi phạm → 409 `REGISTRATION.KEYCLOAK_STATE_INVALID` (thay nuốt lỗi).
6. Trên mọi path kết thúc verify (thành công hoặc business failure đã xử lý) ghi audit row tương ứng.

### 6.4 Terminal & replay semantics
- `COMPLETED` + verify gọi lại: chỉ trả response lưu khi Idempotency-Key khớp bản ghi `SELF_REGISTRATION_VERIFY` đã có; key mới → 409 `REQUEST_STATUS_INVALID` (detail chung, không kèm username/email) — đóng F-10.
- `REJECTED/EXPIRED/CANCELLED` + verify → 409 chung (như hiện tại, giữ nguyên).
- Resend/verify trên request terminal → từ chối theo bảng mục 7/10.

## 7. Resend OTP Design

### 7.1 Endpoint
`POST /v1/user-provisioning/self-registration/{requestId}/resend-otp` — permitAll (cùng chuỗi security matcher mới `/v1/user-provisioning/self-registration/*/resend-otp`), header `Idempotency-Key` bắt buộc (validate như register), `X-Correlation-ID/Id` tôn trọng như hiện có. Response `200` body:
```json
{ "requestId": "...", "status": "PENDING_OTP_VERIFICATION", "maskedEmail": "p***@...", "otpExpiresAt": "...", "resendRemaining": 2, "resendAvailableAt": "..." }
```
Lỗi mapping: 429 `REGISTRATION.RESEND_COOLDOWN`; 429 `REGISTRATION.RESEND_LIMIT_EXCEEDED`; 409 `REQUEST_STATUS_INVALID` cho terminal; 422 `REGISTRATION.OTP_EXPIRED` kèm hướng dẫn đăng ký lại khi registration đã `EXPIRED`; 429 `REGISTRATION.RATE_LIMITED` khi bucket IP/email vượt.

### 7.2 Luồng & business rules
1. Load row `FOR UPDATE` trong `@Transactional resend(requestId, ip, idempotencyKey, correlationId)`.
2. Idempotency operation mới `SELF_REGISTRATION_RESEND` (mở rộng CHECK V18-style trong migration mới — mục 12); replay cùng key trả response cũ.
3. Preconditions: status ∈ {`PENDING_OTP_VERIFICATION`} (không resend khi `OTP_VERIFIED/PARTIAL/READY_TO_ACTIVATE/COMPLETED/REJECTED/CANCELLED/EXPIRED`); `registration_expires_at > now()`; OTP hiện tại chưa redeemed.
4. Cooldown: từ `otp_resent_at` (hoặc `created_at` nếu chưa resend) ≥ `resend-cooldown-seconds` (default 60) — vi phạm → 429 cooldown với `resendAvailableAt`.
5. Cap resend: `otp_resent_count + 1 ≤ resend-max` (default 3) — vượt → 429 limit-exceeded.
6. Sinh OTP mới (SecureRandom, cùng độ dài hiện tại — quyết định độ dài xem mục 14/Q2), salt mới, hash mới, TTL mới; UPDATE các cột OTP + reset attempt/redeemed + `otp_resent_count+1`, `otp_resent_at=now()`, `otp_status='PENDING'` → OTP cũ coi là SUPERSEDED về mặt nghiệp vụ (không dùng lại được vì hash đã thay).
7. Ghi outbox event OTP (mục 9) + audit `OTP_RESENT` + step không đổi.
8. Rate limit multi-key (IP bucket như mục 8; key phụ theo `recipient_email` bucket riêng) tiêu tốn budget **dù tx nghiệp vụ fail** (ghi counter trong `REQUIRES_NEW`).
9. Phân biệt rõ hai khái niệm: "phát hành OTP mới thành công" (response 200 như trên — không hứa email đã đến) và "email delivered" (thuộc notification-service; trạng thái email chỉ quan sát qua D15 status endpoint trả `lastDeliveryFailed` boolean suy từ callback Q3 hoặc để phase sau). Không trả plaintext OTP hay trạng thái delivery chi tiết cho client.

### 7.3 Đồng thời & đa tab
- Row lock bước 1 serialize các resend đồng thời trên cùng request → cooldown tính đúng.
- Hai tab khác nhau trên hai request khác nhau: bị rate-limit key email/IP chặn.
- Client chỉ hiển thị nút resend khi status endpoint trả `canResend=true` và đếm ngược cooldown (mục 11 UX).

## 8. Rate Limiting Design

- Model thống nhất **fixed window theo epoch-bucket**, một công thức duy nhất dùng cho cả ghi và đếm: `bucketStart(now) = now - (epoch(now) % windowSeconds)`. Đếm chỉ `SUM(attempt_count) WHERE ip_address=? AND window_start = bucketStart(now)` (so sánh bằng, không `>=`). Đóng F-05.
- Bảng mở rộng: thêm cột `email VARCHAR(320)`, `kind VARCHAR(16) ∈ {'REGISTER','RESEND'}` vào `self_registration_rate_limit`, PK đổi thành `(kind, key, window_start)` với `key` = IP hoặc email lower() tùy kind — hoặc đơn giản hơn (không phá PK cũ): thêm bảng `self_registration_rate_limit_v2(kind, key_value, window_start, attempt_count, PRIMARY KEY(kind, key_value, window_start))` và bỏ dùng bảng cũ sau backfill trống (bảng cũ chỉ có dữ liệu dev). Ưu tiên phương án v2 để tránh đụng PK đang grant.
- Hạn mức đề xuất (config, wire env): REGISTER per-IP 5/15m (giữ); REGISTER per-email 3/15m; RESEND per-IP 5/15m; RESEND per-request bị cap resend mục 7.5; VERIFY sai OTP đã bị cap 5 bởi OTP attempts (không thêm bucket verify — tránh khóa user thật khi attack). Đóng dư địa distributed-attack phần nào bằng per-email bucket; ghi nhận giới hạn node-đơn (Open Question Q4 về distributed store).
- Ghi counter bằng method repository đánh dấu `@Transactional(propagation = REQUIRES_NEW)` (pattern đã có `markPartialNewTransaction`) gọi **trước** các bước có thể fail trong register/resend → budget tiêu tốn kể cả khi tx chính rollback. Đóng F-06.
- `X-Forwarded-For` chỉ tin khi có proxy-front xác thực (local không có) — TO-BE: config `provisioner.self-registration.trust-forwarded-for` (default false) → khi false dùng `request.getRemoteAddr()`; giữ header chỉ làm fallback khi bật cờ. Đóng phần F-09.
- Wire config: record `@ConfigurationProperties(prefix="provisioner.self-registration")` (record `SelfRegistrationProperties(defaultBranchId, otpTtlMinutes, rateLimit(record MaxAttempts/WindowSeconds, RegisterPerEmail...), resend(record CooldownSeconds,Max), trustForwardedFor)`), xóa constants trùng (F-20).

## 9. Email Delivery Design (notification-service)

Giữ Kafka + outbox hiện có (đúng kiến trúc đang dùng; không thêm broker mới).

1. **Transactional outbox phía provisioner** (đóng F-16/F-04 transit): bảng `identity_schema.registration_otp_outbox (outbox_id UUID PK, request_id UUID NOT NULL, payload JSONB NOT NULL, published_at TIMESTAMPTZ, created_at)` + grant INSERT/SELECT/UPDATE cho provisioner; publisher đổi thành: trong tx register/resend chỉ INSERT outbox; `@Scheduled` (mỗi 1s, `FOR UPDATE SKIP LOCKED` tương tự dispatcher notification) đọc PENDING → gửi Kafka (chờ future có timeout) → `published_at`; retry với backoff; metric `registration.otp.outbox_backlog`. Kafka event vẫn giữ schema — nhưng trường `otpCode` thay bằng `otpCipher` = Base64(AES-256-GCM(otp, key env `REGISTRATION_OTP_ENCRYPTION_KEY`)) + `keyId`; không còn plaintext ở topic/DLT (đóng phần Kafka của F-04; key management: env secret 32-byte base64 — Open Question Q1 cho KMS).
2. **Notification side decrypt-at-send**: `UserRegistrationOtpEvent` thêm `otpCipher`/`keyId`, bỏ `otpCode`; `OtpNotificationService` lưu hash như cũ và lưu `otp_cipher_temp` (giữ cột `plaintext_otp_temp` đổi tên bằng migration — hoặc thêm cột mới và bỏ cũ) cho adapter; `SmtpEmailDeliveryAdapter` decrypt ngay trước khi render HTML rồi gửi; **clear cột temp trên mọi return path** (DELIVERED, FAILED bất kỳ lý do) — plaintext chỉ tồn tại trong bộ nhớ tiến trình trong khoảng gửi; expired-event validate bỏ nhánh "đã hết hạn thì bỏ" thay bằng vẫn ghi token + notification và để adapter đánh FAILED `OTP_TOKEN_EXPIRED` (tạo dấu vết, đóng F-17).
3. **`otp_tokens` superseede & TTL**: thêm unique `(request_id)`; INSERT đổi thành upsert `ON CONFLICT (request_id) DO UPDATE SET otp_code_hash/salt/cipher_temp/expires_at/redeemed_at=NULL/notification_id=NULL/email_sent_at=NULL, created_at=now()` — token mới tự thay token cũ (SUPERSEDED vật lý). Thêm index partial `(expires_at) WHERE redeemed_at IS NULL AND cipher_temp IS NOT NULL` và job `@Scheduled` mỗi 5 phút `UPDATE otp_tokens SET cipher_temp=NULL WHERE expires_at < now() - interval '1 hour'` — dọn mọi nhánh sót (đóng phần storage của F-04).
4. **Mail enablement fail-fast & mock trung thực**: `NotificationMailProperties` `@ConfigurationProperties` (`notification.mail.enabled/from/otp-subject/smtp-required`) — khi enabled mà `spring.mail.host` blank → fail startup với message cấu hình (đóng F-14 phần fail-fast); `MockNotificationDeliveryAdapter` với channel EMAIL + template REGISTRATION_OTP trả FAILED `MOCK_MAIL_DISABLED` thay vì DELIVERED (đóng phần false-positive; các template khác giữ hành vi cũ để không phá test hiện có — kiểm tra ảnh hưởng trong phase test).
5. Template email chuẩn hóa: giữ HTML hiện có, thêm dòng context không nhạy cảm (`requestId` dạng 8 ký tự đầu + giờ gửi) để hỗ trợ CSKH; không đưa email/username đầy đủ vào body; log gửi thất bại bỏ recipient address (chỉ notificationId/tokenId) — đóng F-19. Metrics: `notification.mail.delivery_total{outcome,template}`, `notification.mail.failure_total{error_code}`.
6. DLT OTP: giữ naming `<topic>.DLT`; alert trên `notification.kafka.dlt_total{topic=...otp...}` (ops doc) — nội dung DLT giờ chỉ còn cipher.

## 10. Registration State Machine

Trạng thái hợp lệ (CHECK mới sau migration — mục 12): giữ các giá trị hiện có và thêm `EXPIRED`; bỏ giá trị trung gian `OTP_VERIFIED` khỏi danh sách status registration (OTP verified đã có `otp_status='VERIFIED'` + status giữ `PARTIAL` khi saga dang dở) — **quyết định**: loại `OTP_VERIFIED` làm status registration để không trùng khái niệm với OTP lifecycle (backward-compat: migration đổi các row hiện có `OTP_VERIFIED` → `PARTIAL`; frontend không phụ thuộc giá trị này). Terminal: `COMPLETED`, `REJECTED`, `CANCELLED`, `EXPIRED`.

Transition table (current state × event → next state; ✗ = rejected với error):

| Current | Event | Next | Rule |
|---|---|---|---|
| — (không có row) | register hợp lệ + đủ bucket rate | `PENDING_OTP_VERIFICATION` | branch config có; uniqueness qua unique index; audit `SELF_REGISTRATION_CREATED`; otp_status=PENDING |
| — | duplicate username/email (unique violation hoặc check hit) | ✗ 409 `REGISTRATION.DUPLICATE` | message chung; không tiết field (F-08) |
| `PENDING_OTP_VERIFICATION` | OTP đúng (chưa hết hạn, attempts<cap, registration chưa hết hạn) | (otp_status=VERIFIED) → `PARTIAL` khi saga bắt đầu → `READY_TO_ACTIVATE` sau saga | row lock; audit `OTP_VERIFIED`; mapping conflict → ở `PARTIAL` + 409 `REGISTRATION.MAPPING_CONFLICT` |
| `PENDING_OTP_VERIFICATION` | OTP sai (<cap) | giữ nguyên | attempts+1 atomic; audit attempt không bắt buộc |
| `PENDING_OTP_VERIFICATION` | attempts đạt cap | `REJECTED` | otp_status=LOCKED; audit `SELF_REGISTRATION_REJECTED` reason OTP_MAX_ATTEMPTS |
| `PENDING_OTP_VERIFICATION` | OTP hết hạn khi verify | `REJECTED` | otp_status=EXPIRED; audit reason OTP_EXPIRED |
| `PENDING_OTP_VERIFICATION` | resend hợp lệ | giữ `PENDING_OTP_VERIFICATION` | OTP mới (SUPERSEDED cái cũ); audit `OTP_RESENT` |
| `PENDING_OTP_VERIFICATION` | registration deadline qua (reaper/lazy) | `EXPIRED` | tombstone username/email (mục 12); audit `SELF_REGISTRATION_EXPIRED` |
| `PARTIAL` | verify lại (OTP đã VERIFIED) | saga resume → `READY_TO_ACTIVATE` | không yêu cầu OTP lần nữa; vẫn key-matched replay hoặc key mới hợp lệ vì request chưa terminal |
| `PARTIAL` | resend | ✗ 409 `REQUEST_STATUS_INVALID` | đã bước qua OTP |
| `READY_TO_ACTIVATE` | activate thành công | `COMPLETED` | kiểm tra Keycloak state đầy đủ; audit `SELF_REGISTRATION_COMPLETED` |
| `READY_TO_ACTIVATE` | activate lỗi | giữ `READY_TO_ACTIVATE` | 503 retryable — đã có |
| `COMPLETED` | verify/resend bất kỳ | ✗ 409 chung (trừ replay cùng Idempotency-Key đã lưu) | đóng F-10 |
| `REJECTED`/`EXPIRED`/`CANCELLED` | verify/resend | ✗ 409 chung | terminal |
| bất kỳ non-terminal | `EXPIRED`-reaper | `EXPIRED` | chỉ khi `registration_expires_at < now()` |

Ràng buộc DB mới (thay CHECK status): danh sách `PENDING_OTP_VERIFICATION, PARTIAL, READY_TO_ACTIVATE, COMPLETED, REJECTED, CANCELLED, EXPIRED`; bảng `upr_decision_pair` viết lại cho phép self-reg ở mọi trạng thái với decision NULL (đã đúng tinh thần V19 — viết lại gọn) và staff giữ nguyên. Không giữ trạng thái mâu thuẫn: registration `COMPLETED` ⟹ otp_status='VERIFIED'.

## 11. API Contract

Nguyên tắc: RFC 9457 problem+json với `code/correlationId/traceId/retryable` như convention hiện tại (`ProvisioningExceptionHandler`, `BankingProblems.TYPE_BASE/v1/...`); không phá contract frontend đang dùng (register/verify schema giữ nguyên).

| API | Method & Path | Request | Response 2xx | Lỗi chính (status/code) | Idempotency | Rate limit |
|---|---|---|---|---|---|---|
| Create registration (giữ nguyên) | `POST /v1/user-provisioning/self-registration` | `SelfRegistrationRequest` như AS-IS | `201 SelfRegistrationResponse` (+ thêm `registrationExpiresAt` field — thêm mới không phá client) | 400 `COMMON.VALIDATION_FAILED`; 409 `REGISTRATION.DUPLICATE` (message chung), 409 `IDEMPOTENCY_CONFLICT`; 429 `REGISTRATION.RATE_LIMITED`; 503 `CONFIGURATION_MISSING` | key bắt buộc, actor=IP(remoteAddr hoặc XFF theo config) | per-IP REGISTER, per-email REGISTER |
| Verify OTP (giữ schema, sửa semantics) | `POST .../{requestId}/verify-otp` | `{otpCode}` | `200 OtpVerificationResponse` | 422 `REGISTRATION.OTP_INVALID/OTP_EXPIRED/OTP_MAX_ATTEMPTS`; 404 `COMMON.NOT_FOUND`; 409 `REQUEST_STATUS_INVALID` (terminal — message chung, không username/email; replay cùng key vẫn 200); 409 `REGISTRATION.MAPPING_CONFLICT`; 503 `INTERNAL.DEPENDENCY_UNAVAILABLE` | key bắt buộc; replay chỉ khi key khớp | không bucket riêng (OTP attempts là cap) |
| Resend OTP (mới) | `POST .../{requestId}/resend-otp` | body rỗng | `200 ResendOtpResponse` (mục 7.1) | 429 `REGISTRATION.RESEND_COOLDOWN` / `RESEND_LIMIT_EXCEEDED` / `RATE_LIMITED`; 422 `REGISTRATION.OTP_EXPIRED` (registration EXPIRED); 409 `REQUEST_STATUS_INVALID` | key bắt buộc, operation `SELF_REGISTRATION_RESEND` | per-IP + per-email RESEND + per-request cap |
| Registration status (mới) | `GET .../{requestId}/status` | — | `200 {requestId,status,maskedEmail,otpExpiresAt,resendRemaining,resendAvailableAt,canResend,lastDeliveryFailed}` | 404 `COMMON.NOT_FOUND` | GET, không idempotency-key | bucket đọc nhẹ per-IP (nếu cần; NICE) |

Frontend TO-BE: verify screen thêm nút "Gửi lại mã" disable theo `canResend` + đếm ngược cooldown (gọi resend endpoint, toast theo code mới); status polling NICE (tự refresh mỗi 5s tới khi terminal). Thêm check DOB client-side tuổi ≥15 (SHOULD); truyền maskedEmail bằng sessionStorage thay query param (NICE, đóng F-23 phần URL). Không đổi contract register/verify hiện hành.

## 12. Database Design (migrations đề xuất — đều chạy qua migrator identity)

Đặt tên kế tiếp: `V20__otp_lifecycle_self_registration.sql` (gói tất cả thay đổi schema một lần cho các phase 1–5 để giảm chuỗi migration):

1. `user_provisioning_request`: thêm `otp_status VARCHAR(16) NOT NULL DEFAULT 'PENDING'` + CHECK theo mục 6.1; thêm `otp_resent_count INTEGER NOT NULL DEFAULT 0`, `otp_resent_at TIMESTAMPTZ`; thêm `registration_expires_at TIMESTAMPTZ NOT NULL DEFAULT (now() + interval '30 minutes')`; backfill các row SELF_REGISTRATION hiện có: `otp_status = CASE WHEN otp_redeemed_at IS NOT NULL THEN 'VERIFIED' WHEN otp_attempt_count >= 5 THEN 'LOCKED' WHEN otp_expires_at < now() THEN 'EXPIRED' ELSE 'PENDING' END`.
2. Status CHECK viết lại theo danh sách mục 10 (bỏ `OTP_VERIFIED`, thêm `EXPIRED`); `UPDATE ... SET status='PARTIAL' WHERE request_type='SELF_REGISTRATION' AND status='OTP_VERIFIED'` trước khi đổi CHECK; viết lại `upr_decision_pair` theo mục 10.
3. Tombstone release (đóng F-07/F-21): với row SELF_REGISTRATION terminal mà không hoàn tất: `username := username || ':exp:' || left(request_id::text,8)`, tương tự `email := email || ':exp:' || ...` — unique index lower(username/email) tự giải phóng giá trị gốc; giữ nguyên giá trị gốc trong hai cột mới `registered_username`, `registered_email` (VARCHAR, chỉ để báo cáo/CSKH) cho các row SELF_REGISTRATION. Trigger BEFORE UPDATE bảo vệ: chỉ cho tombstone khi status chuyển tới `EXPIRED`/`REJECTED` và hai cột `registered_*` đã snapshot — tránh sửa tay.
4. Reaper không cần object mới: lazy evaluation trong register/resend/status (`UPDATE ... SET status='EXPIRED' WHERE request_type='SELF_REGISTRATION' AND status IN ('PENDING_OTP_VERIFICATION','PARTIAL') AND registration_expires_at < now() RETURNING request_id` trước khi check uniqueness) + job `@Scheduled` 5 phút chạy cùng UPDATE vì audit (kèm tombstone + audit `SELF_REGISTRATION_EXPIRED`).
5. `user_provisioning_idempotency_record`: operation CHECK thêm `SELF_REGISTRATION_RESEND`.
6. `user_provisioning_audit.action` CHECK thêm: `SELF_REGISTRATION_CREATED`, `OTP_VERIFIED`, `OTP_RESENT`, `SELF_REGISTRATION_COMPLETED`, `SELF_REGISTRATION_REJECTED`, `SELF_REGISTRATION_EXPIRED`.
7. Bảng mới `identity_schema.registration_otp_outbox` (mục 9.1) + grant provisioner SELECT/INSERT/UPDATE.
8. `self_registration_rate_limit_v2` (mục 8) + grant; giữ bảng cũ chỉ-đọc rồi bỏ ở migration sau khi không còn code dùng (NICE dọn).
9. Mapping grant provenance (đóng F-24): migration comment + giữ grant hiện hành; **không** thu hẹp INSERT `user_identity` trong spec này (siết hẹp là mục riêng đã ghi OPERATIONAL_TARGETS) — ghi chú rõ trong migration comment nguồn quyền.
10. notification-service migration `V8__otp_lifecycle_hardening.sql`: `otp_tokens` thêm unique `(request_id)`, thêm cột `otp_cipher_temp` (và drop `plaintext_otp_temp` sau khi code chuyển — cùng migration: `ALTER ... DROP COLUMN plaintext_otp_temp`), partial index cleanup như mục 9.3; attempts giữ nguyên.

Backward compatibility: mọi response hiện hành giữ field; chỉ thêm field mới (`registrationExpiresAt`, resend/status payload). Frontend cũ bỏ qua field mới. Migration phải chạy được trên DB có dữ liệu dev hiện tại (backfill ở mục 12.1 áp cho mọi row khớp).

## 13. Error Code Mapping

Tái dùng ErrorCodes (`platform-error-contract/.../ErrorCodes.java`) và convention problem URI (`BankingProblems.typeUri` → `.../v1/registration/<kebab>`). Thêm/khớp:

| Code | HTTP | retryable | Nơi phát | Ghi chú |
|---|---|---|---|---|
| `REGISTRATION.RATE_LIMITED` | 429 | false | register/resend | giữ |
| `REGISTRATION.DUPLICATE` | 409 | false | register | **đổi detail thành message chung** "Username or email is already registered" (đóng F-08); bắt thêm unique-violation path |
| `REGISTRATION.OTP_INVALID` / `OTP_EXPIRED` / `OTP_MAX_ATTEMPTS` | 422 | false | verify | giữ; detail max-attempts không tiết số dư attempts dưới concurrent (inaccurate) — bỏ phần "N attempts remaining" (đóng phéo F-03 phụ) |
| `REGISTRATION.RESEND_COOLDOWN` | 429 | false | resend | mới |
| `REGISTRATION.RESEND_LIMIT_EXCEEDED` | 429 | false | resend | mới |
| `REGISTRATION.MAPPING_CONFLICT` | 409 | false | verify (saga) | mới — thay nuốt conflict F-12 |
| `REGISTRATION.KEYCLOAK_STATE_INVALID` | 409 | false | activate trong verify | mới |
| `REGISTRATION.STATUS_INVALID` | 409 | false | verify/resend terminal | mới — chuẩn hóa thay `REQUEST_STATUS_INVALID` (giữ code cũ như alias trong 1 release để frontend migrate; toast keys thêm cả hai) |
| `REGISTRATION.EXPIRED` | 422 | false | resend/status khi registration hết hạn | mới |
| `REQUEST_NOT_FOUND` → giữ `COMMON.NOT_FOUND` | 404 | false | verify/resend/status | giữ |
| `IDEMPOTENCY_CONFLICT`/`MISSING_IDEMPOTENCY_KEY`/`INVALID_IDEMPOTENCY_KEY`/`PARTY_REQUIRED`/`CONFIGURATION_MISSING`/client codes rethrow | giữ nguyên hiện trạng | | | không đổi |
| `INTERNAL.DEPENDENCY_UNAVAILABLE` | 503 | **true** | saga | giữ (retryable=true đã đúng) |

Frontend toast keys bổ sung: `REGISTRATION.RESEND_COOLDOWN`, `REGISTRATION.RESEND_LIMIT_EXCEEDED`, `REGISTRATION.STATUS_INVALID`, `REGISTRATION.EXPIRED`, `REGISTRATION.MAPPING_CONFLICT` (cả hai component register/verify).

## 14. Security Considerations

Đối chiếu cụ thể (trích dẫn từ evidence mục H — giữ nguyên URL và câu đã kiểm chứng):

- **OWASP Authentication Cheat Sheet** (https://cheatsheetseries.owasp.org/cheatsheets/Authentication_Cheat_Sheet.html): "Returns in constant time, to protect against timing attacks." → verify dùng `MessageDigest.isEqual` (giữ; vẫn cần vì so sánh hex). Câu về email-as-username có verify trong sign-up: hệ thống không cho login bằng email nên không áp dụng trực tiếp.
- **OWASP Forgot Password Cheat Sheet** (https://cheatsheetseries.owasp.org/cheatsheets/Forgot_Password_Cheat_Sheet.html): "Return a consistent message for both existent and non-existent accounts." → TO-BE một message 409 chung (F-08); "Implement protections against excessive automated submissions such as rate-limiting on a per-account basis…" → per-email bucket RESEND/REGISTER (mục 8); token/code phải "Randomly generated using a cryptographically safe algorithm… Single use and expire after an appropriate period." → SecureRandom + redeem-once + TTL đã có, bổ sung cap/lock trạng thái tường minh.
- **OWASP MFA Cheat Sheet — OTP Handling and Storage** (https://cheatsheetseries.owasp.org/cheatsheets/Multifactor_Authentication_Cheat_Sheet.html): SHOULD "Enforce a short time-to-live", "Ensure OTPs are single use", "Apply strict attempt limits", "Invalidate the OTP on successful verification" — hiện có/TO-BE giữ; SHOULD NOT "Log OTP values / Store OTPs in long-term plaintext form" → **vi phạm hiện tại**: stub log OTP (F-18) và plaintext Kafka/temp (F-04) — TO-BE mục 9 đóng cả hai; RECOMMENDED "Generate OTPs using a cryptographically secure RNG" (đã dùng SecureRandom), "Consider 8-digit or longer codes where usability allows" → Q2 quyết định nâng 8 chữ số (entropy ~26.6 bit) khi frontend cho nhập; "On 'resend', generate a new OTP and overwrite the old record" → đúng thiết kế mục 7.
- **OWASP ASVS 4.0 V2** (https://raw.githubusercontent.com/OWASP/ASVS/master/4.0/en/0x11-V2-Authentication.md): chương ghi rõ "ASVS V2 Authentication… adapted to be a compliant subset of selected NIST 800-63b controls" và "NIST 800-63 considers usernames… public information, SMS and email notifications as 'restricted' authenticator types" → định vị OTP email là authenticator loại restricted: bắt buộc các biện pháp throttling/single-use như TO-BE; không tuyên bố conformant ASVS sau spec này.
- **NIST SP 800-63B** (https://pages.nist.gov/800-63-3/sp800-63b.html): khung normative ("SHALL/SHALL NOT" như trích dẫn) đặt yêu cầu verifier/out-of-band ở §5.1.4 và rate/attempt throttling quanh §5.2.x — tham chiếu mục tiêu thiết kế (không quote câu section cụ thể vì bản fetch không lấy được đoạn đó; ghi nhận là reference anchor).
- **RFC 9457** (https://www.rfc-editor.org/rfc/rfc9457.html): "problem detail to carry machine-readable details…", extension members §3.2 — khớp `code/correlationId/traceId/retryable`; mọi lỗi mới theo mục 13.
- **JDK MessageDigest.isEqual** (https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/security/MessageDigest.html#isEqual(byte%5B%5D,byte%5B%5D)): comparator constant-time — giữ.
- **Postgres locking** (https://www.postgresql.org/docs/current/sql-select.html: "If FOR UPDATE … locks the selected rows against concurrent updates."; SKIP LOCKED/advisory locks tại explicit-locking) → cơ sở cho `FOR UPDATE` verify và SKIP LOCKED outbox/dispatcher.
- **Spring Kafka error handling** (https://docs.spring.io/spring-kafka/reference/kafka/annotation-error-handling.html: "…global error handler…", "…custom recoverer… and a BackOff…") → khớp cấu hình DLT/backoff hiện có; không đổi.

Điểm bảo mật bổ sung: OTP entropy (Q2); AES-GCM key qua env — quay rotates theo ops doc (Q1 KMS); KHÔNG log OTP/email ở bất kỳ mức nào (sửa stub F-18: chỉ log requestId+expiresAt); recipient email không log khi SMTP fail (F-19); PII trong DB: `registered_username/email` chỉ cho audit — không trả API; status endpoint trả masked fields duy nhất theo UUID unguessable (chấp nhận rủi ro, ghi Open Question Q5).

## 15. Test Strategy

Nhóm và test case (Given/When/Then), kèm vị trí đặt test dự kiến:

**Unit (provisioner):**
- U1 `SelfRegistrationServiceTests`: G: OTP TTL config 15m; W: register; T: `otp_expires_at ≈ now+15m`, `otp_status=PENDING`, publisher outbox row tạo, không plaintext trong log captured.
- U2: G: resend cooldown 60s; W: gọi resend sau 30s; T: 429 `RESEND_COOLDOWN`, `resendAvailableAt` đúng; OTP hash không đổi.
- U3: G: `otp_resent_count=3` (max 3); W: resend; T: 429 `RESEND_LIMIT_EXCEEDED`, không outbox event mới.
- U4: G: config trust-forwarded-for=false; W: request mang XFF giả; T: actor/rate-limit dùng remoteAddr.

**Service/Repository integration (Testcontainers Postgres, provisioner):**
- R1: G: hai thread đồng thời verify cùng OTP đúng; W: cả hai submit; T: đúng một thread nhận 200, thread kia 409 redeemed/replay theo key; `otp_redeemed_at` một giá trị; Keycloak create được gọi đúng một lần (mở rộng `SelfRegistrationEndpointIntegrationTests`).
- R2 (atomic attempts): G: OTP sai; W: 6 verify đồng thời sai; T: đúng số attempt tăng = số request (RETURNING), request chuyen `REJECTED` đúng khi count đạt 5; không có response "attempts remaining" sai số dư.
- R3 (unique race): G: hai register username trùng đổ đồng thời; W: cả hai INSERT; T: một 201, một 409 `REGISTRATION.DUPLICATE` (catch DataIntegrityViolation) — không có 500.
- R4 (expiry tombstone): G: row PENDING quá `registration_expires_at`; W: register lại username đó; T: lazy-reaper tombstone cho phép 201; row cũ `EXPIRED`, `registered_username` giữ giá trị gốc.
- R5 (rate-limit fixed window): G: bucket biên epoch; W: 6 register trong 1 bucket; T: lần 6 → 429; sau bước sang bucket mới counter reset đúng (không cộng bucket cũ).
- R6 (budget rollback): G: register fail do duplicate; W: lặp 6 lần; T: bucket per-IP vẫn đếm đủ (REQUIRES_NEW) và lần vượt → 429.
- R7 (mapping conflict): G: `user_identity(issuer,subject)` đã thuộc user khác; W: verify OTP đúng; T: request ở `PARTIAL`, response 409 `REGISTRATION.MAPPING_CONFLICT`, không `COMPLETED`.
- R8 (expired OTP): G: `otp_expires_at` quá khứ; W: verify OTP đúng; T: 422 `OTP_EXPIRED`, status `REJECTED`, otp_status=EXPIRED, không gọi Keycloak.
- R9 (terminal replay): G: request `COMPLETED`; W: verify với key mới; T: 409 chung không chứa username/email; cùng key đã lưu → 200 replay.
- R10 migration/audit: sau chuỗi Flyway V1..V20: assert version `"20"`; mọi hành vi trên đều sinh audit row đúng action mới.

**Notification-service (bổ sung — đóng F-15):**
- N1 `OtpNotificationServiceTests`: G: event hợp lệ; W: consume; T: token upsert theo `(request_id)` (resend event thứ hai SUPERSEDE row: hash mới, cipher mới, redeemed NULL), notification key reuse idempotent, processed_events claim chặn duplicate event thứ hai.
- N2 listener parse: payload sai JSON → IllegalArgumentException (poison → DLT) — unit cho listener mapping.
- N3 `SmtpEmailDeliveryAdapterTests` (mock JavaMailSender): T: gửi thành công → clear cipher/temp trên **mọi** nhánh gồm FAILED/expired/plaintext-missing; DELIVERED reference `smtp-`; expired token → FAILED `OTP_TOKEN_EXPIRED` và temp cleared; cipher decrypt sai key → FAILED `OTP_DECRYPT_FAILED` (không throw ra ngoài port contract).
- N4 mock adapter: mail disabled + EMAIL REGISTRATION_OTP → FAILED `MOCK_MAIL_DISABLED` (các template khác giữ DELIVERED cũ).
- N5 cleanup job: token quá hạn >1h còn cipher → job xóa cipher, không đụng token chưa hết hạn.
- N6 `NotificationDeliveryDispatcher` hiện có: bổ sung case EMAIL OTP fail SMTP → attempt FAILED error_code recorded (đã có khung; thêm assertion template REGISTRATION_OTP).

**Concurrency / Failure recovery / Idempotency / E2E:**
- C1 E2E local (manual script, không CI bắt buộc): Kafka + Mailpit: register → email thứ nhất; resend → email thứ hai chứa OTP mới; verify OTP thứ hai → COMPLETED; login Keycloak bắt UPDATE_PASSWORD.
- C2 outbox provisioner: G: Kafka broker down; W: register; T: outbox row PENDING còn, request 201; broker up → event đến, email gửi; metric backlog giảm.
- I1: cùng Idempotency-Key register/resend/verify với payload khác nhau → 409 `IDEMPOTENCY_CONFLICT` cho cả ba operation mới.

## 16. Implementation Roadmap

Phases theo dependency; mỗi task nêu MUST/SHOULD/NICE.

**Phase 1 — OTP Domain & Security core (MUST)**
Files: `SelfRegistrationService` (verify tx/lock/RETURNING/terminal-replay/mapping-conflict/activate preconditions), `SelfRegistrationRepository`+JDBC (`increment...RETURNING`, dùng `ensureIdentityMapping` port), `UserProvisioningRepository` (reuse), migration `V20` mục 12.1–12.3, ErrorCodes thêm mapping-conflict/status-invalid (alias), tests R1,R2,R7,R8,R9,U1.
AC: mọi test phase pass; không còn đường `COMPLETED` với mapping thiếu; verify atomic hai luồng.

**Phase 2 — Resend OTP + Status API (MUST)**
Files: controller + service (`resendOtp`, `status`), repository (resend SQL), migration mục 12.5 (operation CHECK), security matcher thêm path, frontend `otp-verify-form` nút resend + countdown + status refresh, toast keys mới, tests U2,U3,R-re-send,R9 mở rộng, `SelfRegistrationEndpointIntegrationTests` thêm resend/status cases.
AC: ma trận resend mục 7 hoạt động; status không lộ PII ngoài masked.

**Phase 3 — Rate Limiting & Abuse (MUST)**
Files: `SelfRegistrationProperties` (@ConfigurationProperties wire hết, xóa constants), rate-limit repo v2 + REQUIRES_NEW counter, duplicate catch → 409 chung (đổi message), migration 12.8, `.env.example` provisioner bổ sung đầy đủ biến (default branch, rate-limit, ttl, resend, trust-forwarded-for, encryption key placeholder), tests R3,R5,R6,U4.
AC: bucket nhất quán; fail tốn budget; 409 chung.

**Phase 4 — Email Delivery Reliability & Secret Hygiene (MUST)**
Files: provisioner outbox bảng + scheduled publisher (thay publish-in-tx), AES-GCM encrypt helper + env key; notification `UserRegistrationOtpEvent` schema cipher, `OtpNotificationService`, `OtpTokenRepository`/JDBC (cipher cột, upsert request_id, clear-on-every-exit), `SmtpEmailDeliveryAdapter` decrypt + log sanitize, `MockNotificationDeliveryAdapter` EMAIL hành vi FAILED, mail properties fail-fast, migration notification `V8`, cleanup job, stub publisher log bỏ OTP (F-18), tests N1–N6, C2.
AC: không còn plaintext OTP ở Kafka/DLT/DB sau send/terminal/cleanup; mail disabled không còn DELIVERED giả; startup fail khi cấu hình nửa vời.

**Phase 5 — Registration State Consistency & Observability (SHOULD)**
Files: reaper scheduled + lazy hook, audit action values migration (12.6) + service ghi audit/step cho self-reg, status payload `lastDeliveryFailed` (nếu Q3 giải), metrics计数 mới, docs ops runbook (resend/PARTIAL/EXPIRED flow), tests R4,R10.
AC: row bỏ hoang được `EXPIRED` + tombstone giải phóng username; mọi chuyển trạng thái có audit row.

**Phase 6 — Testing depth & UX polish (SHOULD/NICE)**
NICE: status polling UI; sessionStorage maskedEmail; client DOB age check; entropy 8-digit (Q2); dọn bảng rate-limit cũ; alerting DLT/backlog doc. Tests bổ sung theo-gap khi các phase trước land.

Risk từng phase: P1 chạm verify chạy nhanh hiện tại (thêm lock — đo thử); P4 yêu cầu key env phân phối (Q1) và schema event thay đổi (cùng deploy hai service — version event `schemaVersion=2` với consumer chấp nhận 1&2 trong transition); P5 reaper tombstone là irreversible đối với row cũ — backup trước khi chạy (đã có quy trình backup trong docs ops).

## 17. Acceptance Criteria (tổng)

1. Không còn plaintext OTP: Kafka/DLT, log, DB tạm — chỉ cipher; cipher bị xóa trên mọi exit path và bởi cleanup job (F-04/F-18 đóng).
2. Verify: hai request đồng thời chỉ một thành công; sai OTP tối đa 5 lần rồi `REJECTED`(`otp_status=LOCKED`); hết hạn → `REJECTED`(`EXPIRED`) — có test R1/R2/R8.
3. Resend: cooldown + cap + supersede OTP cũ (OTP cũ không thể verify sau resend) — có test U2/U3 và case verify-by-old-OTP sau resend trả `OTP_INVALID`.
4. Status endpoint chỉ trả masked fields theo UUID; không username/email đầy đủ.
5. Duplicate: mọi đường trùng username/email trả một message 409 chung; không còn 500 do unique race (R3); username/email bị bỏ hoang được giải phóng bởi EXPIRED+tombstone (R4).
6. Terminal request: verify/resend bị 409 chung với key mới; replay chỉ với key đã lưu (R9).
7. Mail: enabled mà thiếu SMTP host → startup fail; mail disabled → EMAIL REGISTRATION_OTP FAILED `MOCK_MAIL_DISABLED`; gửi thật xóa cipher (N3/N4).
8. Migration V20 + notification V8 chạy sạch trên DB có dữ liệu; `currentFlywayVersion()=="20"` trong test provisioner.
9. `.env.example` hai service liệt kê đầy đủ biến mới với comment ngắn; tài liệu ops cập nhật flow resend/PARTIAL/EXPIRED.
10. Toàn bộ reactor `./mvnw -B -ntp verify` pass; frontend `tsc --noEmit` 0 lỗi; toast keys mới phủ hết code list mục 13.

## 18. Open Questions (cần owner quyết trước/during implement)

- **Q1 (P4):** Nguồn khóa AES-GCM: env 32-byte (đề xuất MVP) hay KMS/vault — ai quản rotate `keyId`?
- **Q2 (P6):** Nâng OTP lên 8 chữ số (OWASP SHOULD) — chấp nhận UX nhập 8 số trên mobile không? Nếu giữ 6, ghi rationale.
- **Q3 (P5):** Có cần callback/status từ notification → provisioner để status endpoint trả `lastDeliveryFailed` thật sự (thêm bảng sync topic ngược) không, hay để phase sau và response bỏ field này ở P2?
- **Q4 (P3):** Rate-limit store node-đơn (DB shared — hiện đã share Postgres, đủ cho MVP); có yêu cầu distributed store/Redis sau này không? (không thêm ở phase này).
- **Q5 (P2):** Việc GET status theo UUID không auth được chấp nhận về threat model (UUID unguessable + masked fields) không?
- **Q6 (P1):** Loại status `OTP_VERIFIED` (chuyển历史上 rows về `PARTIAL`) — đồng ý đổi CHECK và mapping này không? (frontend không dùng giá trị đó; test cũ cần cập nhật nếu có tham chiếu).
- **Q7 (P5):** Tombstone biến đổi username/email cũ (`:exp:`) có ổn với yêu cầu lưu vết nghiệp vụ/CSKH không, hay cần bảng reservation riêng để giữ giá trị gốc nguyên vẹn?
- **Q8 (ops):** Ai sở hữu runtime `SELF_REGISTRATION_DEFAULT_BRANCH_ID` (một branch mặc định toàn hệ thống) — có nên cho phép chọn branch theo nguồn đăng ký sau này không?

---
*Spec chỉ mang tính thiết kế; mọi thay đổi thật sự chỉ thực hiện sau khi owner approve roadmap và các Open Question liên quan phase tương ứng.*
