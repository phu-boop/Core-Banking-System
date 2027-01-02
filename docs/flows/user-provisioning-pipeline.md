# Pipeline Tạo User Khách hàng (Staff-Assisted User Provisioning)

Tài liệu mô tả đầy đủ vòng đời tạo user qua nhân viên theo nguyên tắc **Maker–Checker–IAM Operator (3 người tách biệt)**, saga 4 bước, tách biệt kênh 3 frontend và danh mục cấu hình Keycloak/DB để trình bày hoặc kiểm thử E2E.

---

## 1. Tổng quan Kiến trúc & 3 Kênh Frontend

![Kiến trúc và cơ chế tách kênh 3 frontend](./assets/01-channel-isolation.png)

| Kênh | Cổng local | Keycloak Client | Vai trò được phép vào |
|---|---|---|---|
| **Internet Banking** (Khách hàng) | `:3000` | `core-banking-web` | `RETAIL_CUSTOMER` / user mới chưa có quyền staff *(chặn tài khoản staff-only)* |
| **Admin Portal** (Quản trị & Duyệt) | `:3001` | `core-banking-admin` | `BRANCH_MANAGER` (`*:approve`, `branch:admin`, `system:admin`, ...) hoặc IAM Operator (`identity-provisioner-cli:operator`/`approver`) |
| **Teller Portal** (Giao dịch viên) | `:3002` | `core-banking-teller` | `BANK_TELLER` (`BRANCH` + `*:request`, `cash:deposit\|withdrawal`) |

> **Cơ chế tách kênh (Channel Isolation):**
> - Chính sách dùng chung tại `frontend/packages/auth-utils/src/channel-access.mjs`.
> - Cả 3 cổng kiểm tra quyền trực tiếp từ `identity-service` (`GET /v1/identity/me`) ngay tại callback `signIn` — sai kênh thì **không cấp session cookie** và redirect về `/forbidden?reason=wrong_channel`.
> - Hai cổng staff (`:3001`, `:3002`) truyền `prompt=login` lên Keycloak để **không dùng lẫn phiên SSO**.
> - Khi refresh token mỗi 5 phút, nếu quyền bị thu hồi hoặc đổi vai trò, user tự động bị đăng xuất về `/login`.

---

## 2. Sơ đồ Trạng thái Vòng đời (State Machine)

![Sơ đồ trạng thái vòng đời yêu cầu tạo user](./assets/02-state-machine.png)

<details>
<summary>Xem mã nguồn Mermaid</summary>

```mermaid
stateDiagram-v2
    [*] --> PENDING_APPROVAL : 1. Teller tạo yêu cầu
    PENDING_APPROVAL --> CANCELLED : 1b. Chính Teller hủy
    PENDING_APPROVAL --> REJECTED : 2a. Branch Manager từ chối
    PENDING_APPROVAL --> APPROVED : 2b. Branch Manager phê duyệt
    APPROVED --> PARTIAL : 3. Operator Apply (lỗi giữa chừng)
    PARTIAL --> READY_TO_ACTIVATE : 3b. Retry Apply
    APPROVED --> READY_TO_ACTIVATE : 3. Operator Apply (4 bước OK)
    READY_TO_ACTIVATE --> COMPLETED : 4. Operator Activate
    COMPLETED --> [*]
    REJECTED --> [*]
    CANCELLED --> [*]
```

</details>

---

## 3. Sơ đồ Tuần tự End-to-End (Sequence Diagram)

![Sơ đồ tuần tự tạo user Maker Checker IAM Operator](./assets/03-sequence-diagram.png)

<details>
<summary>Xem mã nguồn Mermaid</summary>

```mermaid
sequenceDiagram
    actor Teller as Teller (Maker)
    actor Manager as Branch Manager (Checker)
    actor Operator as IAM Operator
    participant TP as Teller Portal (:3002)
    participant AP as Admin Portal (:3001)
    participant IP as identity-provisioner (:8084)
    participant BS as branch-service (:8082)
    participant PS as party-service (:8081)
    participant KC as Keycloak (:8180)
    participant DB as PostgreSQL (identity_schema)

    Teller->>TP: Lập yêu cầu (NEW_CUSTOMER / LINK_EXISTING_PARTY)
    TP->>IP: POST /internal/v1/user-provisioning/requests (+ Idempotency-Key)
    IP->>DB: Kiểm tra grant user-provisioning:request (BRANCH)
    IP->>BS: GET /internal/v1/branches/{branchId}/reference
    BS-->>IP: status = ACTIVE
    IP->>DB: Insert request (PENDING_APPROVAL), idempotency, audit
    IP-->>TP: 201 Created

    Manager->>AP: Xem hàng đợi & bấm APPROVE / REJECT
    AP->>IP: POST /requests/{id}/decisions (+ Idempotency-Key)
    IP->>DB: Kiểm tra user-provisioning:approve & approver != maker
    IP->>DB: Update status APPROVED/REJECTED, idempotency, audit
    IP-->>AP: 200 OK

    Operator->>AP: Mở /user-provisioning/operations → bấm Apply
    AP->>IP: POST /requests/{id}/apply (+ Idempotency-Key)
    IP->>DB: Kiểm tra role operator & operator != maker & != approver
    Note over IP,DB: Saga 4 bước (lưu user_provisioning_step)
    IP->>PS: 1. PARTY_CREATED (tạo mới hoặc validate Party)
    IP->>KC: 2. KEYCLOAK_USER_CREATED (enabled=false, UPDATE_PASSWORD)
    IP->>DB: 3. IDENTITY_MAPPING_CREATED (insert user_identity ACTIVE)
    IP->>DB: 4. ROLE_ASSIGNED (nếu có chọn role ban đầu)
    IP->>DB: Update status READY_TO_ACTIVATE, audit REQUEST_APPLIED
    IP-->>AP: 200 OK

    Operator->>AP: Nhập Activation reference → bấm Activate
    AP->>IP: POST /requests/{id}/activate (+ Idempotency-Key)
    IP->>KC: Kiểm tra enabled=false & UPDATE_PASSWORD còn hiệu lực
    IP->>KC: Bật enabled=true
    IP->>DB: Update status COMPLETED, audit REQUEST_ACTIVATED
    IP-->>AP: 200 OK
```

</details>

---

## 4. Ma trận Phân quyền & Separation of Duties (SoD)

| Bước | Actor | Tài khoản test mẫu (local) | Quyền bắt buộc | Ràng buộc SoD |
|---|---|---|---|---|
| **1. Create** | Teller (`Maker`) | `teller-core-banking` (`BANK_TELLER` v4) | `user-provisioning:request` (`BRANCH`) | — |
| **1b. Cancel** | Chính Teller tạo | `teller-core-banking` | `user-provisioning:request` (`BRANCH`) | Phải là `initiator_user_id` |
| **2. Approve / Reject** | Branch Manager (`Checker`) | `phu dev` (`BRANCH_MANAGER` v4) | `user-provisioning:approve` (`BRANCH`) | `approver ≠ maker` |
| **3. Apply** | IAM Operator | `iam-operator` | Keycloak `identity-provisioner-cli:operator` + `user_identity ACTIVE` *(+ `user-provisioning:read` để xem list)* | `operator ≠ maker` **VÀ** `operator ≠ approver` |
| **4. Activate** | IAM Operator | `iam-operator` | Giống bước 3 | `operator ≠ maker` **VÀ** `operator ≠ approver` |

> **Nguyên tắc vàng:** Không một tài khoản đơn lẻ nào có thể tự lập → tự duyệt → tự kích hoạt user.

---

## 5. Chi tiết Từng Bảng DB Được Ghi

Toàn bộ bảng nằm trong schema `identity_schema` (riêng bước 1 saga tạo hồ sơ khách hàng trong `party_schema.party`):

| Bảng | Vai trò |
|---|---|
| `identity_schema.user_provisioning_request` | Bản ghi yêu cầu chính, lưu `request_type`, `status`, `branch_id`, `party_id`, `keycloak_user_id`, `kyc_reference`, `customer_request_reference`, `activation_reference`, `decided_by_user_id`. |
| `identity_schema.user_provisioning_idempotency_record` | Chống ghi trùng theo `(actor, operation, idempotency_key)` + `payload_hash` (SHA-256). Khác payload cùng key → `409 IDEMPOTENCY_CONFLICT`. |
| `identity_schema.user_provisioning_step` | Tiến độ từng bước saga (`PARTY_CREATED`, `KEYCLOAK_USER_CREATED`, `IDENTITY_MAPPING_CREATED`, `ROLE_ASSIGNED`, `USER_ACTIVATED`) để retry an toàn khi `PARTIAL`. |
| `identity_schema.user_provisioning_audit` | Nhật ký kiểm toán append-only (`REQUEST_CREATED`, `REQUEST_APPROVED`, `REQUEST_REJECTED`, `REQUEST_APPLIED`, `REQUEST_ACTIVATED`, `REQUEST_CANCELLED`). |
| `party_schema.party` | Hồ sơ khách hàng được tạo ở bước 1 saga (`NEW_CUSTOMER`). |
| `identity_schema.user_identity` | Ánh xạ `(issuer, subject)` của Keycloak → `user_id` + `party_id` (`ACTIVE`). |
| `identity_schema.role_assignment` | Gán role ban đầu nếu nhân viên có chọn ở bước 1 (vd. `RETAIL_CUSTOMER`). |

---

## 6. Thông báo & Trường Tham chiếu Nghiệp vụ

- **Email / Notification:**
  - Luồng **staff-assisted (`NEW_CUSTOMER` / `LINK_EXISTING_PARTY`)** hiện **không** tự gửi email, OTP hay Kafka event.
  - Chỉ luồng **tự đăng ký (`SELF_REGISTRATION`)** mới gửi OTP và email đặt mật khẩu qua `notification-service`.
  - Sau `COMPLETED`, user Keycloak ở trạng thái `enabled = true` nhưng **giữ `UPDATE_PASSWORD`** để khách hàng tự đổi mật khẩu ở lần đăng nhập đầu tiên trên `:3000`.
- **Các mã tham chiếu nghiệp vụ (đánh dấu `FieldHint` đỏ “Chưa tích hợp” trên UI):**
  - `kycReference` — mã hồ sơ eKYC / DMS (ví dụ `KYC-HCM001-20270103-001`, ≤ 128 ký tự).
  - `customerRequestReference` — số phiếu yêu cầu mở user tại quầy, **không trùng** (ví dụ `REQ-HCM001-20270103-001`, ≤ 128 ký tự).
  - `activationReference` — mã biên bản/ticket xác minh trước khi kích hoạt (ví dụ `ACT-HCM001-20270103-001`, ≤ 128 ký tự).

---

## 7. Cấu hình Keycloak & Env Bắt buộc (Checklist Demo/Local)

1. **Service account clients cho `identity-provisioner` (`services/identity-provisioner/.env`):**
   - `user-provisioning-keycloak-admin` → role `realm-management:manage-users` (`PROVISIONER_UP_KEYCLOAK_ADMIN_ENABLED=true`).
   - `user-provisioning-party` → audience `party-service` + roles `party:create`, `party-reference-reader` (`PROVISIONER_UP_PARTY_CLIENT_ENABLED=true`).
   - `user-provisioning-branch` → audience `branch-service` + role `branch-reference-reader` (`PROVISIONER_UP_BRANCH_VALIDATION_ENABLED=true`).
2. **Audience mappers cho 2 portal staff (`core-banking-admin` & `core-banking-teller`):**
   - `account-service`, `identity-service`, `identity-provisioner`, **`notification-service`** (để `StaffUnreadBadge` gọi `/api/notifications/inbox` không bị `401`).
3. **Biến môi trường tách kênh trên frontend:**
   - `teller-portal/.env`: có `IDENTITY_SERVICE_BASE_URL=http://localhost:8080` và `USER_PROVISIONING_BRANCH_ID`.
   - `admin-portal/.env`: có `IDENTITY_SERVICE_BASE_URL=http://localhost:8080` và `USER_PROVISIONING_BRANCH_ID`.
   - `internet-banking/.env`: có `IDENTITY_API_BASE_URL=http://localhost:8080`.

---

## 8. SQL Kiểm chứng Nhanh (Sau Khi Thao tác Demo)

```sql
-- Yêu cầu mới nhất
SELECT request_id, request_type, status, username, party_id, keycloak_user_id, decided_by_user_id, updated_at
FROM identity_schema.user_provisioning_request
ORDER BY created_at DESC LIMIT 5;

-- Chi tiết 4 bước saga
SELECT request_id, step_name, step_status, external_id, updated_at
FROM identity_schema.user_provisioning_step
ORDER BY updated_at DESC LIMIT 10;

-- Audit trail
SELECT request_id, action, result, actor, occurred_at
FROM identity_schema.user_provisioning_audit
ORDER BY occurred_at DESC LIMIT 10;
```

---

## 9. Bước Tiếp theo Trong Chuỗi Khách hàng Mới

![Hành trình tiếp theo sau khi tạo user thành công](./assets/04-next-steps-journey.png)

<details>
<summary>Xem mã nguồn Mermaid</summary>

```mermaid
flowchart LR
    S1["1. Tạo User (COMPLETED)"] --> S2["2. Đặt mật khẩu tạm & đổi mật khẩu đầu tiên"]
    S2 --> S3["3. Mở Tài khoản (:3002/accounts/open → :3001/accounts/approvals)"]
    S3 --> S4["4. Nộp tiền / có số dư Ledger"]
    S4 --> S5["5. Giao dịch trên Internet Banking (:3000)"]
```

</details>
