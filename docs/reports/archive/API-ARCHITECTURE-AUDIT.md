# API Architecture Audit — Core Banking (BFF, API Gateway & Microservices)

**Loại tài liệu:** READ-ONLY AUDIT (AS-IS), kèm phân tích rủi ro và đề xuất TO-BE (chưa triển khai).  
**Ngày audit:** 2026-12-28  
**Phạm vi:** documentation, 4 ứng dụng Next.js, Maven monorepo (`pom.xml`), Docker Compose, Kubernetes manifests, Keycloak realm import, source code controllers/security/clients.  
**Nguyên tắc:** Mọi kết luận đều gắn với evidence (đường dẫn + class/method/config key). Không suy diễn trạng thái triển khai từ tài liệu thiết kế; phần chưa có bằng chứng ghi `NOT VERIFIED` hoặc `GAP`.

---

## 1. Executive Summary

| Câu hỏi | Kết luận AS-IS (có evidence) |
|---|---|
| Hệ thống có API Gateway không? | **KHÔNG.** Không có gateway implementation/route/predicate/filter nào trong `pom.xml`, `services/`, `deploy/local/docker-compose.yml` hay `deploy/kubernetes/local/kustomization.yaml`. `docs/decisions/open-decisions.md` mục 4 ghi `API Gateway technology = OPEN` (PROPOSED, chưa chốt). `api-docs-service` chỉ proxy OpenAPI spec, **không phải** API Gateway. `cloudflared.yaml` là reverse tunnel **đang bị comment out** trong kustomization, không phải gateway. |
| Next.js API Routes đóng vai trò gì? | **BFF (Backend for Frontend) dạng server-side same-origin proxy + API handler**, không phải API Gateway. Route đọc Auth.js session cookie, lấy access token, gọi **trực tiếp từng microservice** theo URL riêng (`ACCOUNT_API_BASE_URL`, `TRANSFER_API_BASE_URL`, `NOTIFICATION_API_BASE_URL`, `IDENTITY_PROVISIONER_API_BASE_URL`), validate input/response, inject branch scope phía server, thêm `no-store`, timeout có hạn. |
| Có đang dùng BFF không? | **CÓ, rõ ràng** (3/3 ứng dụng mới + legacy frontend). BFF theo nghĩa: same-origin route handler phục vụ riêng từng channel, xử lý session/token, che token khỏi browser, shaping request/response. Không phải API aggregator: **không có route nào gọi nhiều microservice để tổng hợp** trong một request được phát hiện. |
| Request từ Frontend đi qua những tầng nào? | `Browser → Next.js BFF (/api/... cùng origin) → Microservice cụ thể (JWT Bearer) → (nếu cần) Identity Service + các service nội bộ qua OAuth2 client_credentials`. **Không có Gateway, không có Next.js middleware/proxy.** |
| Auth/Session ở tầng nào? | **Auth.js (NextAuth v5) trong từng Next.js app** quản lý OIDC Authorization Code + PKCE với Keycloak, lưu access_token/id_token trong encrypted HTTP-only JWT session cookie riêng theo channel. **Backend tự xác minh JWT** (JWKS + issuer + audience + subject) và tự kiểm tra authorization nghiệp vụ (Identity/grants, role claims). |
| Có trùng lặp trách nhiệm Next.js API Routes ↔ API Gateway không? | **Không có trùng lặp vì Gateway không tồn tại.** Tuy nhiên có **trùng lặp kiểm tra bảo mật giữa 4 BFF** (same-origin check, session token, input validation, branch injection, response sanitize) và **phụ thuộc trực tiếp BFF → nhiều service URL** (coupling, không có điểm chính sách tập trung). |

**Điểm nổi bật khác:**
- Có **4** Next.js surface thay vì 3: legacy `frontend/src` vẫn còn song song với 3 app `frontend/apps/*`.
- Không có `middleware.ts` / `proxy.ts`; bảo vệ trang bằng `auth()` trong server component, bảo vệ API bằng `getToken()` trong từng route handler.
- Một luồng public đặc biệt: đăng ký self-service `Browser → /api/register → identity-provisioner /v1/user-provisioning/self-registration` (không dùng JWT người dùng; OTP email + rate-limit theo IP ở provisioner).
- Inter-service dùng REST + OAuth2 `client_credentials` (Keycloak) + `X-Correlation-Id` + RFC 9457 Problem Details; có timeout cấu hình ở Spring (`2s connect / 3s read`) và `10s` ở BFF; **không có retry tự động phía BFF**, có reconcile có chủ đích ở Transfer → Ledger.

---

## 2. System Architecture AS-IS

### 2.1 Bản đồ thành phần (chỉ thành phần có evidence)

```mermaid
flowchart TB
  subgraph Browser["Browser / Channel UI"]
    B1["Internet Banking :3000<br/>(app + legacy frontend/src)"]
    B2["Admin Portal :3001"]
    B3["Teller Portal :3002"]
  end

  subgraph KC["Identity Provider"]
    KEYCLOAK["Keycloak 26.1.3<br/>realm core-banking"]
  end

  subgraph BFF["Next.js BFF (server-side, mỗi app độc lập)"]
    IB_BFF["internet-banking/src/app/api/**<br/>Auth.js + getServerAccessToken + callBackend"]
    AD_BFF["admin-portal/src/app/api/**<br/>Auth.js + provisioning-api"]
    TE_BFF["teller-portal/src/app/api/**<br/>Auth.js + provisioning-api"]
    LEG_BFF["legacy frontend/src/app/api/**<br/>Auth.js + lib/*-api"]
  end

  subgraph Services["Spring Boot Microservices (JVM, REST)"]
    IDP["identity-provisioner :8084"]
    ID["identity-service :8080"]
    PARTY["party-service :8081"]
    BRANCH["branch-service :8082"]
    CORP["corporate-service :8083"]
    ACC["account-service :8085"]
    LEDGER["ledger-service :8086"]
    TRANS["transfer-service :8085 (k8s) / 8087 (local env)"]
    PAY["payment-service :8086"]
    NOTIF["notification-service :8088"]
    AUDIT["audit-service"]
    REPORT["reporting-service"]
    APIDOCS["api-docs-service :8090<br/>(OpenAPI proxy only, NOT gateway)"]
  end

  subgraph Infra["Infrastructure"]
    PG["PostgreSQL (schema per service)"]
    KAFKA["Kafka 3.9"]
  end

  B1 -->|OIDC code+PKCE| KEYCLOAK
  B2 -->|OIDC code+PKCE| KEYCLOAK
  B3 -->|OIDC code+PKCE| KEYCLOAK
  B1 -->|same-origin /api/*| IB_BFF
  B2 -->|same-origin /api/*| AD_BFF
  B3 -->|same-origin /api/*| TE_BFF
  B1 -.->|legacy routes| LEG_BFF

  IB_BFF -->|Bearer user JWT| ACC
  IB_BFF -->|Bearer user JWT| TRANS
  IB_BFF -->|Bearer user JWT| NOTIF
  IB_BFF -->|public, no JWT| IDP
  AD_BFF -->|Bearer user JWT| IDP
  TE_BFF -->|Bearer user JWT| IDP
  LEG_BFF -->|Bearer user JWT| ID, ACC, TRANS, NOTIF

  ACC -->|client_credentials| ID
  ACC -->|client_credentials| PARTY
  ACC -->|client_credentials| LEDGER
  TRANS -->|client_credentials| ID
  TRANS -->|client_credentials| ACC
  TRANS -->|client_credentials| LEDGER
  TRANS -->|client_credentials| CORP
  TRANS -->|client_credentials| PAY
  IDP -->|client_credentials| KEYCLOAK
  IDP -->|client_credentials| PARTY
  IDP -->|client_credentials| BRANCH
  IDP -->|client_credentials| ACC

  Services --> PG
  Services --> KAFKA
```

**Ghi chú trạng thái:**
- `deploy/local/docker-compose.yml` chỉ chạy infra (`postgres`, `keycloak`, `kafka`, `kafka-ui`, `mailpit`), **không** định nghĩa container microservices hay gateway.
- `deploy/kubernetes/local/kustomization.yaml` liệt kê deployments/services ClusterIP cho từng app/service; **không có Ingress, không có Gateway API resource, không có nginx/traefik/kong**.
- `deploy/kubernetes/local/cloudflared.yaml` có sẵn nhưng **bị comment out** (`# - cloudflared.yaml`), mô tả "CHƯA kích hoạt mặc định", chờ duyệt D6/D7 → `NOT DEPLOYED / PROPOSED`.

### 2.2 Tách biệt khái niệm (theo yêu cầu)

| Khái niệm | Có trong AS-IS? | Evidence / Phân biệt |
|---|---|---|
| **BFF** | **CÓ** | `frontend/apps/internet-banking/src/app/api/**`, `.../admin-portal/src/app/api/**`, `.../teller-portal/src/app/api/**`, `frontend/src/app/api/**`. Channel-specific, xử lý session/token, server-side shaping. |
| **API Gateway** | **KHÔNG** | Không có module/service/route predicate/auth filter/rate-limit/CORS tập trung; `docs/decisions/open-decisions.md#4 = OPEN`. |
| **Reverse Proxy / Tunnel** | **PROPOSED, CHƯA BẬT** | `deploy/kubernetes/local/cloudflared.yaml` bị comment trong `kustomization.yaml`. Không đóng vai trò API routing/validation. |
| **Load Balancer** | **NOT VERIFIED** | Mỗi k8s `Service` là `ClusterIP`, `replicas: 1` (vd `deploy/kubernetes/local/transfer-service.yaml`, `internet-banking.yaml`); không có external LB manifest trong repo. |
| **Service Discovery** | **KHÔNG (static config)** | URL tĩnh qua ConfigMap/env: `deploy/kubernetes/local/runtime-config.yaml`, `frontend-config.yaml`, `services/*/src/main/resources/application.yml`. Không có Consul/Eureka/k8s DNS dynamic resolution config ngoài tên Service cố định. |
| **API Aggregator** | **KHÔNG** | Mọi BFF route được kiểm tra đều gọi đúng 1 backend path; `api-docs-service` aggregator chỉ cho `/v3/api-docs`, không cho business API. |

---

## 3. Component Inventory

### 3.1 Frontend surfaces

| Thành phần | Vai trò | Entry points |
|---|---|---|
| `frontend/apps/internet-banking` | Channel khách hàng retail, BFF + UI | `src/auth.ts`, `src/lib/backend-api.ts`, `src/lib/server-session.ts`, `src/app/api/**` (10 route files) |
| `frontend/apps/admin-portal` | Channel staff (shell + user provisioning BFF) | `src/auth.ts`, `src/lib/provisioning-api.ts`, `src/app/api/user-provisioning/requests/**`, `src/app/api/auth/[...nextauth]/route.ts` |
| `frontend/apps/teller-portal` | Channel teller (shell + provisioning BFF) | `src/auth.ts`, `src/lib/provisioning-api.ts`, `src/app/api/user-provisioning/requests/**`, `src/app/api/auth/[...nextauth]/route.ts` |
| `frontend/src` (legacy) | Next.js app cũ vẫn tồn tại, dùng chung `core-banking-web` | `src/auth.ts`, `src/lib/{account,identity,notification,transfer}-api.ts`, `src/app/api/**` |

Shared packages: `frontend/packages/api-contracts`, `frontend/packages/auth-utils`, `frontend/packages/ui` (xem `docs/reports/archive/THREE-FRONTENDS-IMPLEMENTATION-REPORT.md` §6).

### 3.2 Backend services (từ `pom.xml`, `application.yml`, controllers)

| Service | Port default (application.yml) | Nhóm endpoint evidence | Giao tiếp với Frontend/BFF |
|---|---|---|---|
| `identity-service` | 8080 | `GET /v1/identity/me`, `GET /v1/identity/users`, `POST /internal/v1/principals:resolve`, `GET /internal/v1/principals/{userId}` (`IdentityPrincipalController.java`) | Legacy BFF (`IDENTITY_API_BASE_URL`); nội bộ cho Account/Transfer/Notification |
| `identity-provisioner` | 8084 | Public `POST /v1/user-provisioning/self-registration`, `POST .../{requestId}/verify-otp` (`SelfRegistrationController.java`); internal `/internal/v1/user-provisioning/**`, `/internal/v1/provisioning/**`, `/internal/v1/retail-seeds/**` | 3 BFF mới (public register + internal provisioning) |
| `party-service` | 8081 | `/v1/customers`, `/internal/v1/parties/{partyId}/reference`, `/internal/v1/parties/retail-seeds` | Chỉ inter-service |
| `branch-service` | 8082 | Branch reference/create/read (ConfigMap `BRANCH_OPENAPI_URL`, `.../branch-service`) | Chỉ inter-service |
| `corporate-service` | 8083 | Organization, approval policy/request/decision | Chỉ inter-service |
| `account-service` | 8085 | `/v1/accounts/**`, `/internal/v1/accounts/{accountId}/eligibility`, `/internal/v1/accounts/retail-seeds` | Internet Banking BFF + legacy BFF |
| `ledger-service` | 8086 | `/internal/ledger/**` (journals, balance, operations, reversal) | **Chỉ inter-service** (không có BFF route trực tiếp) |
| `transfer-service` | 8085 default; local env hướng dẫn 8087; k8s 8085 | `/v1/transfers/internal/**`, `/v1/transfers/**` | Internet Banking BFF + legacy BFF |
| `payment-service` | 8086 default | `/internal/payments/**` (`PaymentController.java`) | Chỉ inter-service |
| `notification-service` | 8088 | `/v1/notifications/**` (inbox), `/internal/notifications/**` | Internet Banking BFF + legacy BFF |
| `audit-service`, `reporting-service` | theo `application.yml` | audit record / report query | Không có BFF route trực tiếp được phát hiện |
| `api-docs-service` | 8090 | `GET /specs/{serviceName}` (`OpenApiProxyController.java`) | Tài liệu OpenAPI; **không phải gateway** |

> **Config-level observation (không suy diễn runtime):** default port trong `application.yml` của `transfer-service` (8085) trùng `account-service` (8085), và `payment-service` (8086) trùng `ledger-service` (8086). Runtime tách bằng `SERVER_PORT` env (vd `frontend/apps/internet-banking/.env.example` đặt `TRANSFER_API_BASE_URL=http://localhost:8087`; `deploy/kubernetes/local/transfer-service.yaml` đặt `SERVER_PORT=8085`). Xem mục 16.

---

## 4. Frontend API Communication

### 4.1 Câu trả lời cho 6 câu hỏi khảo sát

| # | Câu hỏi | Kết luận + Evidence |
|---|---|---|
| 1 | Frontend gọi trực tiếp Backend hay qua Next.js API Route? | **Qua Next.js API Route cùng origin.** Browser fetch `/api/accounts`, `/api/transfers/internal`, `/api/notifications`, `/api/register`, `/api/user-provisioning/requests`. Ví dụ `frontend/apps/internet-banking/src/components/retail-transfer-form.tsx` (`fetch(path, { credentials: "same-origin" })`), `registration-form.tsx` (`POST /api/register`), `dashboard-summary.tsx` (`GET /api/notifications?limit=100`). Không tìm thấy browser `fetch` tới URL backend/service. |
| 2 | Next.js API Route có proxy request không? | **Có.** `frontend/apps/internet-banking/src/lib/backend-api.ts#callBackend` dựng URL từ `process.env[service]`, thêm `Authorization: Bearer ${accessToken}`, `fetch(..., { cache: "no-store", redirect: "error", signal: AbortSignal.timeout(10_000) })`. `.../api/register/route.ts` & `.../verify/route.ts` proxy thô sang `IDENTITY_PROVISIONER_API_BASE_URL`. Admin/Teller dùng `lib/provisioning-api.ts#callIdentityProvisioner` → shared `requestProvisioningApi`. |
| 3 | Có API Route nào gọi nhiều Microservices để tổng hợp dữ liệu không? | **Không phát hiện.** Mỗi route được kiểm tra gọi đúng 1 service: accounts → Account, transfers → Transfer, notifications → Notification, register → Provisioner, user-provisioning → Provisioner. Bản thân **backend** mới là nơi gọi nhiều service (vd Transfer → Identity + Account + Ledger). |
| 4 | Có API Route nào chỉ xử lý authentication/session? | **Có:** `*/src/app/api/auth/[...nextauth]/route.ts` (`export const { GET, POST } = handlers` từ Auth.js). Ngoài ra `*/src/app/actions.ts` (`signOutAction`) xử lý đăng xuất + Keycloak logout hint, và `server-session.ts#getServerAccessToken` trích token cho mọi route. |
| 5 | Có API Route nào chứa business logic? | **Có, mức "request guarding / shaping", không phải nghiệp vụ lõi.** Ví dụ `api/transfers/internal/route.ts`: `sameOriginMutation`, kiểm tra `Idempotency-Key`, `isValidTransferInput`, inject `TRANSFER_PROCESSING_BRANCH_ID` từ server env, gán `operationType: "INTERNAL"`, `currency: "VND"`. `admin-portal/.../requests/route.ts` & `teller-portal/.../requests/route.ts`: inject `branchId` từ `USER_PROVISIONING_BRANCH_ID`, sanitize response. **Nghiệp vụ lõi (quyền, số dư, ledger, OTP, maker-checker) vẫn nằm ở backend.** |
| 6 | Các API Route có dùng chung một API client không? | **Có trong từng channel, không dùng chung toàn repository.** Internet Banking: `lib/backend-api.ts#callBackend` (chỉ nhận `ACCOUNT_API_BASE_URL \| TRANSFER_API_BASE_URL \| NOTIFICATION_API_BASE_URL`) + 2 route register dùng `fetch` trực tiếp riêng. Admin/Teller: `lib/provisioning-api.ts#callIdentityProvisioner` dùng chung `requestProvisioningApi` từ `@corebank/api-contracts/user-provisioning`. Legacy: `frontend/src/lib/*-api-core.mjs`. |

### 4.2 Env vars liên quan (không chứa secret)

| App | Config keys | Evidence |
|---|---|---|
| `internet-banking` | `AUTH_SECRET`, `AUTH_URL`, `AUTH_KEYCLOAK_ID`, `AUTH_KEYCLOAK_ISSUER`, `ACCOUNT_API_BASE_URL`, `TRANSFER_API_BASE_URL`, `NOTIFICATION_API_BASE_URL`, `IDENTITY_PROVISIONER_API_BASE_URL`, `TRANSFER_PROCESSING_BRANCH_ID` | `frontend/apps/internet-banking/.env.example` |
| `admin-portal` / `teller-portal` | `AUTH_*`, `IDENTITY_PROVISIONER_API_BASE_URL`, `USER_PROVISIONING_BRANCH_ID` | `frontend/apps/{admin,teller}-portal/.env.example` |
| K8s runtime | `ACCOUNT_API_BASE_URL=http://account-service:8085`, `TRANSFER_API_BASE_URL=http://transfer-service:8085`, `NOTIFICATION_API_BASE_URL=http://notification-service:8088`, `IDENTITY_PROVISIONER_API_BASE_URL=http://identity-provisioner:8084` | `deploy/kubernetes/local/frontend-config.yaml` |

**Không có env var nào dạng `API_GATEWAY_URL` / `GATEWAY_BASE_URL` trong frontend.**

### 4.3 BFF route inventory (đã xác minh)

| Channel | Route | Backend đích | Hành vi đặc trưng |
|---|---|---|---|
| Internet Banking | `GET /api/accounts` | `GET {ACCOUNT_API_BASE_URL}/v1/accounts` | token, `parseAccounts`, `no-store` |
| | `GET /api/accounts/[accountId]/balance` | `GET /v1/accounts/{id}/balance` | UUID check, `parsePostedBalance` |
| | `GET /api/notifications`, `POST /api/notifications/[id]/read` | Notification `/v1/notifications...` | limit regex, same-origin check cho POST |
| | `POST /api/transfers/internal`, `GET .../[transferId]`, `POST .../[transferId]/reconcile` | Transfer `/v1/transfers/internal...` | same-origin, idempotency, inject branch & currency |
| | `POST /api/register`, `POST /api/register/[requestId]/verify` | Provisioner public self-registration | **không require session**, forward `Idempotency-Key`, `X-Correlation-Id` |
| | `GET/POST /api/auth/[...nextauth]` | Keycloak (Auth.js) | OIDC handlers |
| Admin Portal | `GET/POST /api/user-provisioning/requests/**` | Provisioner `/internal/v1/user-provisioning/requests/**` | require token, inject `USER_PROVISIONING_BRANCH_ID`, sanitize |
| Teller Portal | `GET/POST /api/user-provisioning/requests/**` | Provisioner `/internal/v1/user-provisioning/requests/**` | tương tự Admin |
| Legacy `frontend/src` | `/api/accounts/**`, `/api/notifications/**`, `/api/transfers/internal/**`, `/api/auth/[...nextauth]` | Identity, Account, Transfer, Notification | `lib/*-api.ts`, `getToken` trực tiếp |

---

## 5. BFF Analysis

**Phân loại: BFF (Backend for Frontend) + thin API proxy + API handler cho Auth.js.** Không phải API Gateway, không phải aggregator.

**Trách nhiệm BFF hiện tại (evidence):**
1. **Session/token boundary:** `getServerAccessToken()` (`*/src/lib/server-session.ts`) gọi `next-auth/jwt#getToken` với `AUTH_SECRET` + cookie name riêng; access token **không bao giờ trả về browser** (`docs/reports/archive/THREE-FRONTENDS-IMPLEMENTATION-REPORT.md` §4).
2. **Transport tới backend:** `backend-api.ts#callBackend` / `provisioning-api.ts#callIdentityProvisioner`: URL allowlist theo env, `validateSecureUrl` (chặn HTTP khi production), `Bearer`, `Idempotency-Key`, `no-store`, `AbortSignal.timeout(10_000)`, pass-through RFC 9457 problem (`readProblem`, `backendErrorBody`).
3. **CSRF/same-origin guard (chọn lọc):** `sameOriginMutation()` so sánh `Origin` với `AUTH_URL`; dùng ở `POST /api/transfers/internal`, `POST .../reconcile`, `POST /api/notifications/[id]/read`, `teller-portal .../requests`. **Không thấy** ở `/api/register`, `/api/register/[id]/verify`, `admin-portal GET`.
4. **Input/response contract:** `isUuid`, `isValidTransferInput`, `parseAccounts`, `parseRetailTransfer`, `parsePostedBalance`, `parseNotifications`, `sanitizeProvisioningResponse`, `parseProblem`.
5. **Server-side scope injection:** `TRANSFER_PROCESSING_BRANCH_ID`, `USER_PROVISIONING_BRANCH_ID` không bao giờ lấy từ browser.
6. **Không có middleware/proxy tập trung:** `find frontend -name middleware.ts -o -name proxy.ts` (bỏ qua `node_modules`) → không có file nào; `next.config.ts` của 3 app không có rewrite/proxy.

**Đánh giá:** Đây là BFF đúng nghĩa theo định nghĩa (channel-specific, server-side, giấu token, shaping). Tuy nhiên bị **nhân bản 4 lần** (legacy + 3 app) với cơ chế tương tự nhưng implementation riêng.

---

## 6. API Gateway Analysis

### 6.1 Kết luận: **NOT PRESENT**

Kiểm tra toàn diện:
- `pom.xml` `<modules>`: 16 modules, **không có** gateway module.
- `services/` listing: `account-service`, `api-docs-service`, `audit-service`, `branch-service`, `corporate-service`, `identity-provisioner`, `identity-service`, `ledger-service`, `notification-service`, `party-service`, `payment-service`, `reporting-service`, `service-template`, `transfer-service` — **không có** `gateway`/`api-gateway`.
- `deploy/local/docker-compose.yml`: chỉ `postgres`, `keycloak`, `kafka`, `kafka-ui`, `mailpit`.
- `deploy/kubernetes/local/kustomization.yaml`: chỉ các Deployment/Service ở trên + ConfigMap/NetworkPolicy; **không có Ingress / Gateway / nginx / Kong / Traefik / Spring Cloud Gateway**.
- `rg "gateway|Gateway|spring-cloud-gateway|kong|nginx|traefik" deploy services`: chỉ khớp `network-policy.yaml` (k8s NetworkPolicy **deny ingress**, không phải gateway) và **comment** trong `services/identity-provisioner/.../web/UserProvisioningController.java`: *"access is controlled by network policy and BFF/API gateway"* — comment mô tả ý định, **không phải implementation**.

### 6.2 Các thành phần dễ bị nhầm lẫn

| Thành phần | Tại sao KHÔNG phải Gateway |
|---|---|
| `services/api-docs-service` (`OpenApiProxyController.java`, `GET /specs/{serviceName}`) | Chỉ đọc/proxy `/v3/api-docs` từ `*_OPENAPI_URL` trong `runtime-config.yaml`; không route business request, không auth filter, không rate limit. `docs/reports/archive/CURRENT_SYSTEM_GUIDE-2026-11-23.vi.md` §3 ghi rõ "Không phải API Gateway". |
| `deploy/kubernetes/local/network-policy.yaml` | `default-deny-ingress` + `allow-same-namespace-ingress` (podSelector:{}). Là network segmentation tầng L3/L4, **không** phải L7 API gateway. |
| `deploy/kubernetes/local/cloudflared.yaml` | Reverse tunnel, **bị comment out** trong kustomization ("CHƯA kích hoạt mặc định"). Dù bật cũng chỉ là tunnel/edge routing, không thay thế gateway policies. |
| `api-docs-service` / `frontend-config.yaml` | Không có `Rate limiting`, `CORS`, `Correlation ID filter`, `Request/Response transformation` tập trung. |

### 6.3 Gateway capability matrix (AS-IS)

| Tính năng | Trạng thái | Evidence thay thế / Ghi chú |
|---|---|---|
| Gateway routes & predicates | **GAP / NOT PRESENT** | Routing nằm rải trong BFF env vars + `@RequestMapping` của từng service |
| Service discovery | **Static** | DNS tên Service k8s + env URLs |
| Auth filter tập trung | **GAP** | Mỗi Spring service tự validate JWT; BFF tự đọc session |
| Authz filter tập trung | **GAP** | Backend tự enforce; BFF chỉ inject branch scope |
| Rate limiting | **Partial** | Có ở `SelfRegistrationService` (theo IP, `self-registration.rate-limit.max-attempts`, `.../identity-provisioner/src/main/resources/application.yml`); không có global gateway limiter |
| CORS tập trung | **NOT VERIFIED / không có cấu hình gateway** | BFF cùng origin nên không cần CORS browser↔BFF; Spring services không thấy `CorsFilter` tập trung |
| Correlation / Trace ID | **Có rải rác** | `X-Correlation-Id` / `X-Correlation-ID` đọc trong `UserProvisioningController`, `SelfRegistrationController`, `AccountController`, `TransferController` (`CorrelationIdFilter`); `management.tracing.propagation.type: w3c` trong `application.yml` |
| Timeout / retry tập trung | **GAP** | BFF `AbortSignal.timeout(10_000)`; Spring `spring.http.client.connect-timeout: 2s`, `read-timeout: 3s`; reconcile thủ công Transfer→Ledger |
| Request/Response transformation | **Nằm ở BFF** | `parse*`, `sanitize*`, `backendErrorBody` |

---

## 7. Authentication & Authorization Flow

### 7.1 Thành phần & nơi phát hành/lưu trữ/xác minh

| Câu hỏi | Trả lời AS-IS + Evidence |
|---|---|
| Browser giữ thông tin auth nào? | **Chỉ các HTTP-only, SameSite=Lax Auth.js cookies** (tên riêng từng app: `internet.authjs.session-token`, `admin.authjs.session-token`, `teller.authjs.session-token`, `csrf-token`, `state`, `pkce.code_verifier`, `nonce` — xem `*/src/auth.ts`). Response `Set-Cookie` secure khi production. **Không có access token trong localStorage/sessionStorage hay JS.** |
| Next.js giữ session như thế nào? | Auth.js v5 `session: { strategy: "jwt", maxAge: 60*60 }`; JWT callback lưu `token.accessToken = account.access_token`, `token.idToken = account.id_token`. Session là JWE cookie do `AUTH_SECRET` mã hóa. **Không có refresh token flow** được phát hiện trong `callbacks`. |
| Next.js gọi Backend bằng access token nào? | Chính `account.access_token` do Keycloak phát cho public OIDC client (`core-banking-web`, `core-banking-admin`, `core-banking-teller`), lấy lại bằng `getToken()` trong `server-session.ts`, gắn `Authorization: Bearer ...` trong `callBackend` / `callIdentityProvisioner`. **Không có token exchange / client_credentials ở BFF.** |
| Gateway hay Backend xác minh JWT? | **Backend tự xác minh.** Mỗi service là Spring Security OAuth2 Resource Server: `NimbusJwtDecoder.withJwkSetUri(...)`, `JwtValidators.createDefaultWithIssuer(...)`, audience validator, subject validator. Ví dụ `AccountSecurityConfiguration.java`, `IdentitySecurityConfiguration.java`, `TransferSecurityConfiguration.java`, `LedgerSecurityConfiguration.java`, `ProvisionerSecurityConfiguration.java`, `PaymentSecurityConfiguration.java`. |
| Microservice có kiểm tra authorization độc lập không? | **Có.** Ví dụ: `AccountAuthorizationService.requireList/requireRead/requireManage` gọi Identity principal + grant `account:read` scope `SELF`; `IdentityPrincipalController#userDirectory` dùng `@PreAuthorize("hasAuthority('core-banking-web:user-directory-reader')")`; `IdentityPrincipalController#resolveReference` dùng `@PreAuthorize("hasAuthority('identity-principal-resolver')")`; `UserProvisioningController#apply/#activate` dùng `@PreAuthorize("hasAuthority('operator')")` + business grants; `ChannelAuthorizationService.requireRetailSubmit`; Ledger `@PreAuthorize` authorities `ledger-journal-writer` v.v. |
| Có nguy cơ tin tưởng sai dữ liệu từ Frontend/BFF không? | **Đã được thiết kế chống lại ở các luồng đã kiểm chứng:** BFF inject server-side branch (`TRANSFER_PROCESSING_BRANCH_ID`, `USER_PROVISIONING_BRANCH_ID`), Account không dùng Party ID từ client (`CURRENT_SYSTEM_GUIDE.vi.md` §6.2), `sameOriginMutation` chặn mutation từ origin khác. **Tuy nhiên còn khoảng trống** (xem mục 11: R1, R2, R5, R7). |

### 7.2 Keycloak realm & audience

`deploy/local/keycloak/realm-core-banking.json`:
- Client `core-banking-web`: public, Standard Flow, PKCE S256, redirect `http://localhost:3000/api/auth/callback/keycloak`, post-logout `http://localhost:3000/login`, audience mappers thêm `identity-service`, `account-service`, `transfer-service`, `notification-service` vào **access token only**.
- Client `identity-provisioner-cli`: device authorization grant, audience `identity-provisioner` (dùng cho CLI).
- Service account clients (`corporate-party-client`, `transfer-corporate-client`) dùng cho inter-service `client_credentials`.
- **Đối chiếu GAP:** `core-banking-admin` và `core-banking-teller` **chưa có trong realm import** (`frontend/apps/{admin,teller}-portal/.env.example` ghi "client ID is a proposed name only"; `docs/reports/archive/THREE-FRONTENDS-IMPLEMENTATION-REPORT.md` §4 xác nhận chưa verify). Audience cho `identity-provisioner` trên `core-banking-web` cũng **không thấy** trong realm import, trong khi `/api/register/[id]/verify` forward không JWT (public) còn các luồng Admin/Teller cần audience phù hợp → `NOT VERIFIED / GAP`.

### 7.3 CSRF / Cookie

- Auth.js tạo `csrf-token` cookie và Kiểm tra `Origin` qua `sameOriginMutation` ở các mutation quan trọng; Spring resource server `csrf.disable()` + `STATELESS` (đúng cho Bearer JWT stateless, không dùng session cookie ở backend).
- `session: strategy jwt`, `httpOnly`, `sameSite: lax`, `secure` khi production.
- Logout: `signOutAction` (`*/src/app/actions.ts`) lấy `idToken` từ cookie để dựng Keycloak logout URL (`createKeycloakLogoutUrl`) rồi `signOut`.

---

## 8. Inter-service Communication

### 8.1 Mẫu chung (evidence)

- **Protocol:** REST/HTTP JSON (Spring `RestClient` / `RestTemplate`), Kafka cho event async (`banking.transfer.events.v1`, `banking.user-registration.otp.v1` — `application.yml` của provisioner/notification/transfer).
- **Authentication:** OAuth2 `client_credentials` lấy token từ Keycloak token endpoint (`spring.security.oauth2.client.registration.*`, `authorization-grant-type: client_credentials`), gắn `Bearer`. Không thấy mTLS giữa các service (`NOT VERIFIED / không có evidence`).
- **Propagation:** BFF propagates **user access token** tới service đầu vào; service đầu vào dùng **service token riêng** khi gọi tiếp (ví dụ Transfer → Ledger không forward user token mà dùng `ledger-service` client registration). Transfer có truyền `jwt.getTokenValue()` xuống `RetailTransferService.submit` để gọi Identity/Account với user token (`TransferController#submitInternal`).
- **Correlation:** `X-Correlation-Id` / `X-Correlation-ID` + W3C tracing propagation (`management.tracing.propagation.type: w3c`).
- **Timeout:** `spring.http.client.connect-timeout: 2s`, `read-timeout: 3s` trong `application.yml` của account/transfer/identity/provisioner/notification; BFF `AbortSignal.timeout(10_000)`.
- **Error contract:** `spring.mvc.problemdetails.enabled: true` + `ProblemAuthenticationEntryPoint` / `ProblemAccessDeniedHandler` từ `platform-error-contract`, RFC 9457 Problem Details (`docs/specifications/api/ERROR-HANDLING-CONTRACT.md`, `docs/decisions/ADR-015-error-handling-contract.md`).

### 8.2 Matrix inter-service (có evidence)

| Caller | Callee | Client class / Endpoint | Auth |
|---|---|---|---|
| Account | Identity | `IdentityPrincipalClient` → `/v1/identity/me` | user Bearer |
| Account | Party | `OidcPartyReferenceClient` → `/internal/v1/parties/{partyId}/reference` | `client_credentials` (`party-service`) |
| Account | Ledger | `HttpLedgerBalanceClient` → `/internal/ledger/accounts/{accountId}/balance` | `client_credentials` (`ledger-service`) |
| Transfer | Identity | `IdentityPrincipalClient` | user Bearer |
| Transfer | Account | `HttpAccountEligibilityClient` → `/internal/v1/accounts/{accountId}/eligibility` | user Bearer |
| Transfer | Ledger | `HttpLedgerExecutionClient` → `/internal/ledger/journals`, `/internal/ledger/operations/{operationKey}` | `client_credentials` (`ledger-service`) |
| Transfer | Corporate | `CorporateApprovalClient` | `client_credentials` |
| Transfer | Payment | `PaymentSubmissionClient` → `/internal/payments` | `client_credentials` |
| Provisioner | Party / Branch / Account / Keycloak Admin | `OidcUserProvisioningPartyClient`, `OidcUserProvisioningBranchClient`, `OidcUserProvisioningKeycloakClient`, `UserProvisioningClientConfiguration` | `client_credentials` |

---

## 9. Real Request Flow Traces

### Flow 1: User Registration (IMPLEMENTED)

`RegistrationForm → /api/register → identity-provisioner → Kafka → Notification (OTP)`, sau đó `OtpVerifyForm → /api/register/[requestId]/verify → identity-provisioner`

1. **Frontend:** `frontend/apps/internet-banking/src/components/registration-form.tsx#submit` validate client, sinh `Idempotency-Key = crypto.randomUUID()`, `POST /api/register` (`credentials: "same-origin"`).
2. **BFF:** `frontend/apps/internet-banking/src/app/api/register/route.ts#POST` — **không kiểm tra session** (public), đọc `Idempotency-Key`, `X-Correlation-Id` (hoặc random UUID), `fetch(`${PROVISIONER_BASE}/v1/user-provisioning/self-registration`)` với `PROVISIONER_BASE = process.env.IDENTITY_PROVISIONER_API_BASE_URL ?? "http://localhost:8084"`, **không gắn Bearer**, passthrough status/payload, lỗi mạng → `503 {"error":"unavailable"}`.
3. **Backend nhận:** `services/identity-provisioner/.../config/ProvisionerSecurityConfiguration.java` `permitAll()` cho 2 path self-registration; `SelfRegistrationController#register` → `SelfRegistrationService.register(body, ip, idempotencyKey, correlationId)`: kiểm tra rate limit theo IP (`extractClientIp` đọc `X-Forwarded-For`), idempotency, uniqueness; lưu `PENDING_OTP_VERIFICATION` + OTP hash; publish event qua `RegistrationOtpPublisher` → Kafka topic `banking.user-registration.otp.v1` → `notification-service` gửi email OTP (adapter mail cấu hình `NOTIFICATION_MAIL_ENABLED`).
4. **Verify:** `frontend/apps/internet-banking/src/components/otp-verify-form.tsx` → `frontend/apps/internet-banking/src/app/api/register/[requestId]/verify/route.ts#POST` → `SelfRegistrationController#verifyOtp` → `SelfRegistrationService.verifyOtp`: validate OTP/idempotency, chạy saga tạo Party, Keycloak user, Identity mapping, activate.
5. **Response về Frontend:** BFF trả nguyên status/payload upstream; form nhận `requestId` → redirect `/register/verify?requestId=...&email=...`.

> **GAP:** BFF register routes **không có `AbortSignal.timeout`**, **không có same-origin check**, **không parse/sanitize response**, dùng default `http://localhost:8084` (không đi qua `validateSecureUrl`), và proxy tới endpoint public của service nội bộ. Response cuối saga activate (đã bật user) **chưa có evidence tự động đăng nhập/đổi mật khẩu lần đầu** trong UI → `NOT VERIFIED`.

### Flow 2: Internet Banking Authentication (IMPLEMENTED)

`Browser → Next.js (Auth.js) → Keycloak → Auth.js cookie → Backend JWT validation`

1. Page bảo vệ `frontend/apps/internet-banking/src/app/page.tsx` (và `/accounts`, `/transfers/internal`) gọi `auth()`; nếu không có session → `redirect("/login")`.
2. `src/auth.ts`: `NextAuth` với `Keycloak({ clientId: AUTH_KEYCLOAK_ID ?? "core-banking-web", clientSecret: "", checks: ["pkce","state","nonce"], client: { token_endpoint_auth_method: "none" }, authorization: { params: { scope: "openid profile email" } } })`, `session: { strategy: "jwt", maxAge: 3600 }`.
3. OIDC Authorization Code + PKCE: Keycloak (`deploy/local/keycloak/realm-core-banking.json`, client `core-banking-web`) phát `access_token` (có audience `identity-service`, `account-service`, `transfer-service`, `notification-service`) + `id_token` qua callback `/api/auth/callback/keycloak` (`src/app/api/auth/[...nextauth]/route.ts`).
4. Callback `jwt({ token, account })` lưu `token.accessToken`, `token.idToken` vào Auth.js JWE cookie `internet.authjs.session-token` (`httpOnly`, `sameSite=lax`, `secure` khi production).
5. Mọi BFF route gọi `getServerAccessToken()` (`src/lib/server-session.ts`) → `getToken({ secret: AUTH_SECRET, cookieName: "internet.authjs.session-token" })` → trả access token.
6. Backend xác minh độc lập bằng JWKS/issuer/audience, rồi resolve `(issuer, sub)` sang Core Banking identity qua `GET /v1/identity/me` (`IdentityPrincipalController#currentPrincipal` → `IdentityPrincipalService.resolve`). Keycloak login thành công nhưng thiếu Identity ACTIVE mapping → 403 (`frontend/README.md`).
7. Logout: `src/app/actions.ts#signOutAction` lấy `idToken` làm `id_token_hint`, dựng Keycloak logout URL, `signOut({ redirectTo: logoutUrl })`, callback `redirect` cho phép URL logout hợp lệ (`isKeycloakLogoutUrl`).

> **GAP:** Không có evidence về **refresh token** hay token rotation; `maxAge: 60*60` nghĩa là hết hạn sau 1h phải đăng nhập lại. Admin/Teller OIDC clients chưa có trong realm import → `NOT VERIFIED`.

### Flow 3: Account Query (IMPLEMENTED)

`Browser → GET /api/accounts → BFF → Account Service → Identity Service (và có thể Party/Ledger)`

1. **Frontend:** `frontend/apps/internet-banking/src/app/accounts/page.tsx` / `src/components/account-directory.tsx` (và `retail-transfer-form.tsx#useEffect`) gọi `GET /api/accounts` cùng origin (có thể thêm `/api/accounts/[accountId]/balance`).
2. **BFF:** `src/app/api/accounts/route.ts#GET` → `getServerAccessToken()` → `callBackend("ACCOUNT_API_BASE_URL", "/v1/accounts", token)`; `backend-api.ts` gắn `Bearer`, timeout 10s, `no-store`; parse bằng `parseAccounts`; trả `{ accounts }` hoặc `backendErrorBody(result)` giữ nguyên status + RFC 9457 problem.
3. **Không có Gateway:** URL lấy trực tiếp `ACCOUNT_API_BASE_URL` (`http://localhost:8085` local, `http://account-service:8085` k8s).
4. **Account Service:** `AccountController#list` → `AccountAuthorizationService.requireList(jwt)` → gọi Identity Service (`IdentityPrincipalClient` → `GET /v1/identity/me` hoặc internal resolve) để lấy `partyId` đáng tin cậy + grant `account:read` scope `SELF`; `service.listForParty(partyId)`. `AccountSecurityConfiguration` validate JWT (issuer/audience/subject).
5. **Balance** (`AccountController#balance` → `AccountBalanceService` → `HttpLedgerBalanceClient` → `GET {LEDGER_BASE_URL}/internal/ledger/accounts/{accountId}/balance` với `client_credentials` token) — đây là **backend gọi thêm service phụ thuộc**, BFF không aggregate.
6. **Response:** số account bị che 4 ký tự cuối; không trả số đầy/balance/transaction cho browser-side code (`frontend/README.md`, `docs/reports/archive/CURRENT_SYSTEM_GUIDE-2026-11-23.vi.md` §6.2).

### Flow 4: Inter-service Communication (IMPLEMENTED — Transfer → Identity/Account → Ledger)

Chọn luồng thực tế: `POST /api/transfers/internal` → `TransferController#submitInternal` → `RetailTransferService#submit` → `HttpLedgerExecutionClient#postInternalJournal`.

1. **Caller:** `transfer-service` (`TransferController#submitInternal`, `ChannelAuthorizationService.requireRetailSubmit`).
2. **Callee #1 & #2:** `IdentityPrincipalClient` lấy principal; `AccountEligibilityClient` gọi `GET {ACCOUNT_API_BASE_URL}/internal/v1/accounts/{accountId}/eligibility` với user access token (`jwt.getTokenValue()` truyền vào `RetailTransferService.submit`) để xác minh cả 2 account thuộc cùng Party, `ACTIVE`, `VND`.
3. **Callee #3:** `HttpLedgerExecutionClient#postInternalJournal` → `POST {LEDGER_BASE_URL}/internal/ledger/journals` với **service token** OAuth2 `client_credentials` (`clientRegistrationId("ledger-service")`, `principal("transfer-service")`), header `X-Correlation-Id`, body gồm `transactionId`, `operationKey = idempotencyKey`, `enforceSufficientFunds = true`, 2 entry DEBIT/CREDIT.
4. **Protocol & timeout:** REST/HTTP JSON, `RestTemplate`, `spring.http.client.connect-timeout: 2s`, `read-timeout: 3s` (`services/transfer-service/src/main/resources/application.yml`); Ledger validate JWT + `@PreAuthorize` authority (`LedgerSecurityConfiguration.java`).
5. **Error handling (`RetailTransferService#submit`):**
   - `ServiceIdentityRejectedException` (401/403 từ Ledger) → fail-fast, không chuyển trạng thái mơ hồ.
   - `422` → `FAILED` + `INSUFFICIENT_FUNDS`, gửi notification.
   - `ResourceAccessException | HttpServerErrorException | RestClientException` (timeout/5xx) → `markUnknown(...)` giữ trạng thái `UNKNOWN`/`PROCESSING`, **không tự retry ngay**.
   - `DuplicateKeyException` → đọc lại bản ghi hiện có (idempotency).
   - `reconcile` (`POST /api/transfers/internal/{transferId}/reconcile`): gọi `GET /internal/ledger/operations/{operationKey}`; nếu 404 → `retryLedgerPost` dùng lại `operationKey`; nếu `POSTED` → `SETTLED`.

---

## 10. Architecture Diagrams

### 10.1 AS-IS System Architecture
Xem mục 2.1.

### 10.2 Frontend → Backend Request Flow

```mermaid
sequenceDiagram
  participant Br as Browser (Internet Banking)
  participant BFF as Next.js BFF (/api/*)
  participant AS as Auth.js / Keycloak
  participant Svc as Account|Transfer|Notification Service
  participant IdS as Identity Service
  participant Led as Ledger Service

  Br->>BFF: GET /api/accounts (same-origin cookie)
  BFF->>AS: getToken(AUTH_SECRET, internet.authjs.session-token)
  AS-->>BFF: accessToken (Keycloak JWT)
  BFF->>Svc: GET /v1/accounts, Authorization Bearer accessToken, timeout 10s
  Note over BFF,Svc: Không qua API Gateway; URL từ ACCOUNT_API_BASE_URL
  Svc->>Svc: JwtDecoder (JWKS, issuer, audience, subject)
  Svc->>IdS: resolve principal + grant account:read SELF
  IdS-->>Svc: partyId tin cậy
  Svc-->>BFF: 200 {accounts: masked} hoặc RFC9457 Problem
  BFF-->>Br: parseAccounts() / backendErrorBody() + no-store

  opt Balance / Transfer submit
    BFF->>Svc: GET /v1/accounts/{id}/balance hoặc POST /v1/transfers/internal
    Svc->>IdS: resolve principal (user Bearer)
    Svc->>Led: /internal/ledger/... (OAuth2 client_credentials service token)
    Led-->>Svc: journal / balance
    Svc-->>BFF: result
    BFF-->>Br: parsed JSON
  end
```

### 10.3 Authentication Flow

```mermaid
sequenceDiagram
  participant U as User/Browser
  participant App as Next.js (Auth.js v5)
  participant KC as Keycloak (core-banking)
  participant BFF as BFF route handler
  participant MS as Microservice (OAuth2 Resource Server)

  U->>App: GET / (chưa có session)
  App-->>U: redirect /login → signIn("keycloak")
  U->>KC: Authorization Code + PKCE(S256) + state + nonce
  KC-->>App: authorization code → token exchange
  KC-->>App: access_token (aud: account/transfer/notification/identity-service), id_token
  App->>App: jwt callback lưu accessToken, idToken vào JWE cookie httpOnly (maxAge 3600)
  App-->>U: Set-Cookie internet.authjs.session-token

  U->>BFF: GET /api/accounts (cookie tự động)
  BFF->>BFF: getToken() → accessToken
  BFF->>MS: Authorization Bearer user access_token
  MS->>KC: JWKS (/certs) + validate issuer/audience/sub
  MS->>MS: @AuthenticationPrincipal Jwt → Identity/grant check
  MS-->>BFF: 200 / 401 / 403 / Problem
  BFF-->>U: JSON (không chứa token)

  U->>App: signOutAction()
  App->>BFF: getToken() → idToken (logout_hint)
  App-->>U: redirect Keycloak end_session_endpoint → /login
```

### 10.4 Inter-service Communication

```mermaid
flowchart LR
  IB["Internet Banking BFF"] -->|user JWT| TR["transfer-service"]
  TR -->|user JWT| ID["identity-service<br/>/v1/identity/me"]
  TR -->|user JWT| AC["account-service<br/>/internal/v1/accounts/{id}/eligibility"]
  TR -->|client_credentials token<br/>POST /internal/ledger/journals| LG["ledger-service"]
  TR -->|client_credentials| CP["corporate-service"]
  TR -->|client_credentials| PM["payment-service"]
  AC -->|client_credentials| PT["party-service"]
  AC -->|client_credentials| LG
  PR["identity-provisioner"] -->|client_credentials| KC["Keycloak Admin"]
  PR -->|client_credentials| PT
  PR -->|client_credentials| BR["branch-service"]
  PR -->|client_credentials| AC
  PR -.->|Kafka: banking.user-registration.otp.v1| NF["notification-service"]
  TR -.->|Kafka: banking.transfer.events.v1| NF
```

### 10.5 API Gateway / BFF Responsibility Boundaries (AS-IS vs GAP)

```mermaid
flowchart TB
  subgraph Edge["Edge / Ingress"]
    X1["API Gateway: NOT PRESENT<br/>(OPEN-DECISIONS #4 = OPEN)"]
    X2["cloudflared tunnel: PROPOSED, commented out"]
  end

  subgraph BFFLayer["BFF (hiện hữu) — trách nhiệm channel"]
    B1["Session cookie / Auth.js token extraction"]
    B2["Same-origin check + input validation"]
    B3["Branch scope injection (server env)"]
    B4["Per-service URL routing + Bearer forwarding"]
    B5["Response parse/sanitize + Problem pass-through"]
  end

  subgraph ServiceLayer["Microservices — trách nhiệm nghiệp vụ & bảo mật"]
    S1["JWT validation (JWKS/issuer/audience)"]
    S2["Identity principal + business grants"]
    S3["Domain rules / Ledger / OTP / Maker-checker"]
    S4["OAuth2 client_credentials cho inter-service"]
  end

  X1 -.->|GAP| BFFLayer
  X2 -.->|NOT ENABLED| BFFLayer
  BFFLayer -->|"1 BFF route = 1 service path"| ServiceLayer

  classDef gap stroke-dasharray: 5 5;
  class X1,X2 gap;
```

---

## 11. Problems & Risks

> Chỉ liệt kê vấn đề **có evidence trong source/config**, không đưa best practice suông.

| ID | Vấn đề | Evidence | Mức ảnh hưởng | Risk | Nguyên nhân | Hướng xử lý đề xuất |
|---|---|---|---|---|---|---|
| R1 | **Không có API Gateway / điểm kiểm soát L7 tập trung** | `pom.xml`, `deploy/kubernetes/local/kustomization.yaml`, `docs/decisions/open-decisions.md#4 = OPEN` | Mọi request business đi thẳng BFF → service; chính sách rate-limit/CORS/audit lưu lượng không tập trung | **HIGH** | Quyết định gateway còn OPEN; BFF được dùng thay thế tạm thời | Chọn Option B (mục 13); triển khai gateway chính sách (authz coarse, rate limit, correlation, mTLS) trước khi mở rộng channel/service |
| R2 | **Routing & client BFF bị nhân bản 4 lần, cấu hình phân tán** | `frontend/src/lib/*-api.ts`, `frontend/apps/internet-banking/src/lib/backend-api.ts`, `frontend/apps/{admin,teller}-portal/src/lib/provisioning-api.ts`, `frontend-config.yaml` | Thêm service/channel phải sửa nhiều app; dễ lệch timeout, error map, security check | **MEDIUM** | 4 Next.js surface độc lập, không dùng chung HTTP client/route policy | Tách shared server-side API client package (hiện mới chia sẻ `api-contracts`, `auth-utils`); thống nhất policy; dần retire legacy `frontend/src` |
| R3 | **BFF public register proxy thiếu hardening so với BFF authenticated** | `api/register/route.ts`, `api/register/[requestId]/verify/route.ts`: không session, không `sameOriginMutation`, không `AbortSignal.timeout`, không `validateSecureUrl`, default `http://localhost:8084`, passthrough payload | Endpoint public có thể bị lạm dụng/SSRF cấu hình sai khi deploy; response lỗi upstream lộ ra browser | **HIGH** | Hai route viết riêng bằng `fetch` thô, không đi qua `callBackend` | Đưa qua shared client có timeout + URL validation; thêm same-origin/CSRF guard; giới hạn rate limit ở edge/gateway; chỉ forward field tối thiểu |
| R4 | **Cổng nội bộ `/internal/...` phụ thuộc network policy + BFF, không có gateway enforcement** | Comment `UserProvisioningController.java` ("access is controlled by network policy and BFF/API gateway"); `deploy/kubernetes/local/network-policy.yaml` chỉ `allow-same-namespace-ingress` (pods trong cùng namespace gọi được nhau) | Pod bị compromise trong namespace có thể gọi `/internal/v1/user-provisioning/**` nếu có token hợp lệ | **HIGH** | Chưa có gateway/mTLS/service mesh; NetworkPolicy không phân biệt service | Gateway + mTLS hoặc NetworkPolicy siết theo label + service-account token audience; frontend BFF tách namespace riêng |
| R5 | **Thiếu refresh token / token rotation; session 1h** | `*/src/auth.ts` (`maxAge: 60*60`, không có `refresh` callback), `getServerAccessToken()` trả null khi hết hạn | Người dùng bị đăng xuất giữa giao dịch; BFF trả 401 | **MEDIUM** | Auth.js dùng access token làm session, không lưu refresh token | Cân nhắc refresh token (hoặc silent renew) trong Auth.js với HTTP-only cookie; đảm bảo backend vẫn là authority |
| R6 | ** Không có centralized rate limiting/CORS/request transformation** | Bảng 6.3; rate limit chỉ có ở `SelfRegistrationService` | Public API khác (ngoài registration) không có giới hạn; CORS/edge policy không đồng nhất | **MEDIUM** | Không có gateway; BFF cùng origin nên không bật CORS | Gateway áp rate limit theo client/IP/route; CORS chỉ cho phép origin đã đăng ký; chuẩn hóa header phản hồi |
| R7 | **Token propagation: user JWT được forward tới nhiều service; service dùng service-token riêng** | `TransferController#submitInternal` truyền `jwt.getTokenValue()` vào `RetailTransferService`; `HttpLedgerExecutionClient` dùng `client_credentials`; realm `core-banking-web` có 4 audience mappers | Token audience rộng; nếu một service bị lệch kiểm tra audience/grant sẽ có escalation ngang | **MEDIUM** | Thiếu token exchange/audience hẹp per-service tại gateway | Thu hẹp audience/scope, cân nhắc token exchange tại gateway cho inter-service; audit định kỳ audience mapper |
| R8 | **Error response chưa đồng nhất giữa BFF routes** | `backend-api.ts#readProblem` giữ RFC 9457; nhưng `api/register/*.ts` trả `{error:"invalid_request"}` / passthrough payload; `provisioning-api.ts#errorResponse` chỉ `{error, code}` | Client phải xử lý nhiều shape lỗi; khó debug correlation | **LOW–MEDIUM** | Shared client chỉ áp dụng cho một số route | Chuẩn hóa `Problem` contract ở BFF + gateway; luôn trả `correlationId` |
| R9 | **Port default trùng trong `application.yml`** | `account-service` 8085 vs `transfer-service` 8085; `ledger-service` 8086 vs `payment-service` 8086 | Chỉ đúng khi runtime override `SERVER_PORT`; dễ sai khi chạy local không env | **LOW** | Default port chưa tách trong source config | Đổi default port riêng biệt hoặc tài liệu hóa bắt buộc `SERVER_PORT`; **không tự sửa trong audit này** |
| R10 | **Admin/Teller chưa có OIDC client/audience trong realm import** | `deploy/local/keycloak/realm-core-banking.json` chỉ có `core-banking-web`, `identity-provisioner-cli`, 2 service-account client; `frontend/apps/{admin,teller}-portal/.env.example` ghi proposed | Đăng nhập 2 portal này chưa thể xác minh/chạy với realm hiện tại | **HIGH (functional GAP)** | Realm chưa được provision cho 2 channel mới | Provision client/role/audience riêng cho Admin & Teller; verify campaign authenticated E2E trước khi mở rộng BFF |
| R11 | **Single point of failure tiềm ẩn khi đưa Gateway vào tương lai, và hiện tại BFF là SPO cho channel** | Mỗi app `replicas: 1` (`internet-banking.yaml`, `transfer-service.yaml` v.v.) | Mất BFF = mất channel; mất service = mất luồng phụ thuộc | **MEDIUM** | Chưa có HA/scale-out được cấu hình | Scale BFF & gateway ≥2 replicas, readiness probe, graceful shutdown, circuit breaker/timeout |
| R12 | **Legacy frontend song song với 3 app mới cùng client OIDC** | `frontend/src/auth.ts` vs `frontend/apps/internet-banking/src/auth.ts` đều default `core-banking-web`; `docs/reports/archive/THREE-FRONTENDS-IMPLEMENTATION-REPORT.md` §2 "Kept the legacy frontend in place" | Hai mã nguồn BFF cùng nghiệp vụ dễ drift; hai cookie name khác nhau trên cùng origin | **MEDIUM** | Chưa retire legacy app | Lập kế hoạch chuyển traffic & retire `frontend/src`, giữ một BFF chính cho Internet Banking |

---

## 12. Architecture Options Comparison

### Option A — Next.js BFF → Microservices (giữ AS-IS, chuẩn hóa)

| Tiêu chí | Đánh giá |
|---|---|
| Ưu điểm | Đơn giản nhất, khớp code hiện tại; browser không thấy token; channel-specific shaping & branch injection dễ; không cần hạ tầng mới; phù hợp với quyết định BFF trong code. **UNVERIFIED historical reference:** `docs/plans/THREE-FRONTENDS-IMPLEMENTATION-PLAN.md` is not present in the repository. |
| Nhược điểm | Mỗi channel tự implement BFF → trùng lặp (R2, R12); không có điểm tập trung cho rate limit/audit/edge authz (R1, R6); BFF phụ thuộc trực tiếp nhiều service URL; khó mở rộng sang partner/mobile API không phải Next.js. |
| Security | Tốt ở ranh giới browser (token ẩn), **yếu ở ranh giới internal** (`/internal/**` chỉ dựa network policy + JWT service). |
| Operational complexity | Thấp nhất; nhưng scale-out/observability rải rác. |
| Performance | Ít hop nhất (1 hop BFF → service); latency thấp. |
| Maintainability | Trung bình nếu không tách shared client; thấp nếu giữ 4 BFF song song. |
| Scalability | Mở rộng channel = nhân bản BFF; mở rộng service = sửa env nhiều app. |
| Phù hợp 3 frontend | Internet Banking: good; Admin/Teller: shell đang hoạt động nhưng thiếu OIDC client + nghiệp vụ (R10). |

### Option B — Next.js BFF → API Gateway → Microservices

| Tiêu chí | Đánh giá |
|---|---|
| Ưu điểm | Giữ BFF cho channel shaping/session/token ẩn; Gateway tập trung routing, rate limit, CORS, correlation, coarse authz, mTLS, audit lưu lượng, circuit breaking; BFF chỉ cần 1 URL `GATEWAY_BASE_URL`; dễ thêm channel/service sau này; khớp `OPEN-DECISIONS #4` và ý định trong comment `UserProvisioningController.java`. |
| Nhược điểm | Thêm 1 hop & 1 thành phần vận hành (SPO nếu không HA); cần định nghĩa rõ ranh giới để **không trùng authz/validation** giữa BFF ↔ Gateway; chi phí setup certs/config/policy. |
| Security | **Mạnh nhất**: browser ↔ BFF (session, CSRF), BFF ↔ Gateway (mTLS + service/user token), Gateway ↔ Service (mTLS/audience hẹp), Service vẫn authorize độc lập. |
| Operational complexity | Cao nhất (3 tầng, gateway HA, policy-as-code, observability). |
| Performance | Thêm 1 network hop (~ms trong cluster) + gateway CPU; bù lại có timeout/circuit breaker tập trung. |
| Maintainability | Cao nếu tách rõ: BFF = channel UX/session, Gateway = traffic/security policy, Service = business. |
| Scalability | Tốt nhất cho nhiều channel + nhiều microservice. |
| Phù hợp 3 frontend | Rất phù hợp: mỗi channel giữ BFF riêng (cookie, redirect, branch scope riêng) nhưng chung một Gateway chính sách. |

### Option C — Frontend → API Gateway → Microservices (không có BFF riêng)

| Tiêu chí | Đánh giá |
|---|---|
| Ưu điểm | Ít tầng nhất; gateway là single entry; ít code Next.js server. |
| Nhược điểm | **Không phù hợp kiến trúc hiện tại**: browser sẽ phải giữ access token (hoặc gateway quản lý session OIDC tập trung), mất lợi ích "token không bao giờ xuống browser"; mất server-side branch injection & channel-specific response sanitize của 3 portal; phải viết lại toàn bộ `src/app/api/**`; Auth.js session/cookie riêng từng channel bị thay thế. |
| Security | Rủi ro cao hơn nếu browser giữ Bearer token (XSS); nếu gateway giữ session thì trở thành SPO auth cho mọi channel và khó tách policy Admin/Teller vs customer. |
| Operational complexity | Trung bình (1 gateway, 0 BFF) nhưng migration lớn. |
| Performance | Tốt (1 hop ít hơn Option B). |
| Maintainability | Trung bình; channel differences phải đẩy hết vào gateway config → gateway phình to. |
| Scalability | Tốt cho service, kém cho channel heterogeneity. |
| Phù hợp 3 frontend | **Kém**: 3 portal có OIDC client/cookie/scope khác nhau và yêu cầu branch scope riêng; hiện đã có BFF hoạt động. |

---

## 13. Recommended TO-BE Architecture

**Khuyến nghị: Option B — Next.js BFF → API Gateway → Microservices**, triển khai **theo giai đoạn**, không thay đổi AS-IS trong audit này.

**Lý do (bám evidence):**
1. BFF **đã tồn tại và có giá trị thực**: Auth.js session riêng từng channel, token không xuống browser, server-side branch injection (`TRANSFER_PROCESSING_BRANCH_ID`, `USER_PROVISIONING_BRANCH_ID`), response sanitization — bỏ BFF (Option C) là lùi lại bảo mật và phải viết lại nhiều code đã kiểm chứng.
2. Gateway **đang là GAP có evidence**: `OPEN-DECISIONS #4`, không có rate-limit/CORS/edge authz/mTLS tập trung, `/internal/**` đang dựa NetworkPolicy + BFF. Option A không giải quyết các GAP này khi số channel/service tăng.
3. Option B cho phép **thu hẹp dần coupling**: BFF chỉ cần `GATEWAY_BASE_URL` thay vì 4–5 service base URL; gateway là nơi chuẩn hóa routing, correlation, timeout, circuit breaker, rate limit; **backend vẫn là authority cuối cùng** cho identity/grant/nghiệp vụ (đúng ADR-013, ADR-014).

**Ranh giới trách nhiệm TO-BE (tránh trùng lặp):**

| Tầng | Được làm | KHÔNG làm |
|---|---|---|
| Next.js BFF | OIDC/Auth.js session, CSRF same-origin, channel UX shaping, inject branch/processing context, parse/sanitize response cho channel | Không hardcode URL từng microservice; không tự quyết định business grant; không lặp rate-limit global |
| API Gateway | Static/dynamic routing, coarse authn (JWT verify/audience), rate limit, CORS, mTLS ingress với BFF, `X-Correlation-Id`, timeout/circuit breaker, audit traffic | Không chứa business rule (số dư, ledger, maker-checker, OTP); không thay Identity grant |
| Microservices | JWT + audience + Identity principal/grant + business rules + own audit; OAuth2 `client_credentials` inter-service | Không tin Party/branch/amount do client gửi; không phụ thuộc BFF để an toàn |

---

## 14. Migration Roadmap (TO-BE, chưa triển khai)

| Phase | Mục tiêu | Hành động đề xuất (không thực hiện trong audit) | Evidence thúc đẩy | Exit criteria |
|---|---|---|---|---|
| **P0 — Consolidate BFF (nhỏ, rủi ro thấp)** | Giảm trùng lặp & bịt lỗ public proxy | Dùng chung server HTTP client/timeout/URL-validation cho `/api/register*`; thống nhất error contract; retire dần legacy `frontend/src`; provision OIDC client + audience cho Admin/Teller | R2, R3, R10, R12 | 1 shared client; `/api/register*` có timeout + same-origin guard; Admin/Teller đăng nhập được E2E |
| **P1 — Quyết định & project Gateway** | Chốt công nghệ (OPEN #4) | Đánh giá Spring Cloud Gateway / Kong / Envoy theo mTLS, JWT, rate-limit, Kubernetes; đặt cấu hình route `/v1/accounts/**`, `/v1/transfers/**`, `/v1/notifications/**`, `/v1/user-provisioning/self-registration/**`, chặn mặc định `/internal/**` từ BFF | `OPEN-DECISIONS.md#4`, R1, R4 | ADR mới cho gateway; policy config có test; `/internal/**` bị chặn từ ngoài |
| **P2 — Shadow / dual-run Gateway** | Giảm rủi ro chuyển traffic | BFF trỏ sang `GATEWAY_BASE_URL`; gateway forward tới service hiện tại; so sánh status/latency/correlation; bật rate-limit + CORS + mTLS | R1, R6, R7 | 100% traffic BFF qua gateway; không regression E2E (accounts, transfer, register, notifications) |
| **P3 — Siết internal & HA** | Bảo mật & độ tin cậy | mTLS gateway↔service, siết NetworkPolicy theo label, scale BFF/gateway ≥2 replicas, circuit breaker, centralized metrics/tracing | R4, R7, R11 | `/internal/**` chỉ chấp nhận service identity; HA drill pass |
| **P4 — Mở rộng channel** | Thêm channel không đụng service URL | Mobile/partner hoặc channel mới dùng chung gateway; BFF mới chỉ cần session + channel shaping | Option B scalability | Thêm 1 BFF không sửa service env config |

---

## 15. Evidence & File References

### Documentation
- `README.md`, `BANKING_ARCHITECTURE.md`, `CURRENT_STATUS.md`, `PROJECT_ROADMAP.md`
- `docs/reports/archive/CURRENT_SYSTEM_GUIDE-2026-11-23.vi.md` (§2–§8), `docs/decisions/open-decisions.md` (mục 4), `docs/specifications/api/ERROR-HANDLING-CONTRACT.md`
- `docs/decisions/ADR-010-phase-1-technical-baseline.md`, `ADR-013-identity-authoritative-user-authorization.md`, `ADR-014-role-permission-and-identity-grant-framework.md`, `ADR-015-error-handling-contract.md`
- UNVERIFIED historical reference: `docs/plans/THREE-FRONTENDS-IMPLEMENTATION-PLAN.md` (not present in repository); `docs/reports/archive/THREE-FRONTENDS-IMPLEMENTATION-REPORT.md`, `frontend/README.md`

### Frontend
- `frontend/src/auth.ts`, `frontend/src/.env.example` (`frontend/.env.example`), `frontend/src/app/api/**`, `frontend/src/lib/{account,identity,notification,transfer}-api.ts`
- `frontend/apps/internet-banking/src/auth.ts`, `src/lib/{backend-api,server-session,api-error}.ts`, `src/app/api/**` (10 route files), `src/app/{actions.ts,page.tsx,register/page.tsx,register/verify/page.tsx,accounts/page.tsx,transfers/internal/page.tsx}`, `src/components/{registration-form,otp-verify-form,retail-transfer-form,dashboard-summary,account-directory}.tsx`, `.env.example`
- `frontend/apps/admin-portal/src/auth.ts`, `src/lib/{provisioning-api,server-session}.ts`, `src/app/api/user-provisioning/requests/**`, `src/app/api/auth/[...nextauth]/route.ts`, `.env.example`
- `frontend/apps/teller-portal/src/auth.ts`, `src/lib/{provisioning-api,server-session}.ts`, `src/app/api/user-provisioning/requests/**`, `.env.example`
- `frontend/packages/auth-utils/src/secure-url.mjs`, `frontend/packages/api-contracts/**` (tham chiếu trong imports)

### Deployment / Identity
- `deploy/local/docker-compose.yml`, `deploy/local/keycloak/realm-core-banking.json`
- `deploy/kubernetes/local/kustomization.yaml`, `network-policy.yaml`, `runtime-config.yaml`, `frontend-config.yaml`, `cloudflared.yaml`, `internet-banking.yaml`, `transfer-service.yaml`

### Backend
- `pom.xml`
- `services/identity-service/src/main/java/com/banking/platform/identity/web/IdentityPrincipalController.java`, `config/IdentitySecurityConfiguration.java`
- `services/identity-provisioner/src/main/java/com/banking/platform/identityprovisioner/config/ProvisionerSecurityConfiguration.java`, `web/SelfRegistrationController.java`, `web/UserProvisioningController.java`, `application/SelfRegistrationService.java`, `src/main/resources/application.yml`
- `services/account-service/src/main/java/com/banking/platform/account/web/AccountController.java`, `config/AccountSecurityConfiguration.java`, `application/AccountAuthorizationService.java`, `integration/{IdentityPrincipalClient,OidcPartyReferenceClient,HttpLedgerBalanceClient}.java`, `src/main/resources/application.yml`
- `services/transfer-service/src/main/java/com/banking/platform/transfer/web/TransferController.java`, `config/TransferSecurityConfiguration.java`, `application/{ChannelAuthorizationService,RetailTransferService}.java`, `integration/{HttpLedgerExecutionClient,HttpAccountEligibilityClient,IdentityPrincipalClient,PaymentSubmissionClient,CorporateApprovalClient}.java`, `src/main/resources/application.yml`
- `services/ledger-service/src/main/java/com/banking/platform/ledger/config/LedgerSecurityConfiguration.java`
- `services/payment-service/src/main/java/com/banking/platform/payment/web/PaymentController.java`, `config/PaymentSecurityConfiguration.java`
- `services/api-docs-service/**/OpenApiProxyController.java`, `src/main/resources/application.yml`
- `services/notification-service/src/main/resources/application.yml`

---

## 16. Open Questions / Unverified Areas

| Mục | Trạng thái | Cần kiểm tra thêm |
|---|---|---|
| Khả năng triển khai thực tế (runtime) | **NOT VERIFIED** | Audit này là static source/config review; không gọi API, không đọc runtime logs/DB. `deploy/local/docker-compose.yml` không chạy microservices; k8s manifest có sẵn nhưng không có evidence cụm đang chạy. |
| Admin/Teller OIDC clients, roles, audiences | **NOT VERIFIED / GAP** | Realm import chưa có `core-banking-admin`, `core-banking-teller`; cần provision realm + test đăng nhập thực tế và kiểm tra audience cho `identity-provisioner`. |
| Refresh token / session renewal | **NOT VERIFIED (không có evidence)** | Kiểm tra Keycloak client settings & Auth.js callbacks trong runtime; hiện `auth.ts` không có refresh logic. |
| mTLS giữa BFF ↔ Service / Service ↔ Service | **NOT VERIFIED (không có evidence)** | Kiểm tra deployment/service mesh/ingress TLS终止 thực tế; source chỉ có OAuth2 Bearer. |
| CORS policy thực tế | **NOT VERIFIED** | Không tìm thấy `CorsConfiguration` tập trung; cần kiểm tra nếu có edge/tunnel bật sau D6/D7. |
| External Load Balancer / Ingress / Public hostname | **NOT VERIFIED** | Chỉ có `ClusterIP` services + `cloudflared.yaml` (comment out); chờ quyết định D6/D7. |
| Trạng thái production của self-registration saga (Keycloak/Party/Account apply + activate) | **NOT VERIFIED E2E** | `SelfRegistrationService.verifyOtp` có code saga, nhưng chưa có evidence chạy thật với Keycloak + Notification mail provider; adapter notification hiện là mock/outbox (`CURRENT_SYSTEM_GUIDE.vi.md` §3). |
| Xung đột default port giữa services | **CONFIG-LEVEL ONLY** | Cần xác nhận runtime `SERVER_PORT` override cho môi trường chạy đồng thời (local vs k8s). |
| Correlation ID chuẩn hóa `X-Correlation-Id` vs `X-Correlation-ID` | **PARTIAL** | Code đọc cả hai (`UserProvisioningController`, `SelfRegistrationController`); cần kiểm tra filter ở tất cả service & gateway tương lai. |
| Legacy frontend `frontend/src` có còn nhận traffic không | **NOT VERIFIED** | Có song song với `frontend/apps/internet-banking`; cần xác nhận routing/edge sau D6/D7. |
