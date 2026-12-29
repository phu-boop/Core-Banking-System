# Implementation Plan — Option B: Next.js BFF → API Gateway → Microservices

| Field | Value |
|---|---|
| **Status** | **PROPOSED — CHƯA TRIỂN KHAI** (chờ owner review & duyệt các decision gate) |
| **Ngày lập** | 2026-12-28 |
| **Liên quan** | [API Architecture Audit](../audits/api-architecture-audit.md), [OPEN-DECISIONS #4](../architecture/OPEN-DECISIONS.md), [ADR-010](../adr/ADR-010-phase-1-technical-baseline.md), [ADR-012](../adr/ADR-012-phase-2-identity-party-corporate-branch.md), [ADR-013](../adr/ADR-013-identity-authoritative-user-authorization.md), [ADR-014](../adr/ADR-014-role-permission-and-identity-grant-framework.md), [ADR-015](../adr/ADR-015-error-handling-contract.md) |
| **Phạm vi plan** | Lập kế hoạch và danh sách thay đổi dự kiến; **không** sửa code/config/runtime trong bước này |

---

## 1. Mục tiêu & nguyên tắc

**Mục tiêu TO-BE:** Giữ nguyên BFF của 3 channel (đã có evidence hoạt động), đưa **một API Gateway duy nhất** làm điểm kiểm soát L7 tập trung giữa BFF và các microservice, giảm coupling BFF → service URLs, bịt các GAP đã nêu trong audit (R1, R3, R4, R6, R7, R8, R11, R12).

**Nguyên tắc bắt buộc (bám ADR):**
1. **Gateway không thay thế authorization nghiệp vụ.** Identity Service + business grants vẫn là authority (ADR-013/014); Gateway chỉ làm coarse authn/audience/route allowlist, rate limit, CORS, correlation, timeout/circuit breaker.
2. **Gateway không nuốt/sửa RFC 9457 Problem Details** (ADR-015 đã loại phương án *"E — Gateway absorbs errors"*). Gateway chỉ **thêm/hoàn thiện** `X-Correlation-Id`, giữ nguyên status + body + `code`/`retryable` từ service.
3. **Browser ↔ BFF không đổi**: access token vẫn nằm trong Auth.js HTTP-only JWE cookie, không bao giờ xuống JS.
4. **Không đổi business API path/DTO** đã có (`/v1/accounts`, `/v1/transfers/internal/**`, `/v1/notifications/**`, `/v1/user-provisioning/self-registration/**`) để tránh vỡ contract với UI đang chạy.
5. **Mọi thay đổi có rollback** (dual-run/feature flag trước khi cutover).

---

## 2. Decision Gate — cần owner chốt TRƯỚC khi viết code

| Gate | Quyết định cần có | Khuyến nghị (PROPOSED) | Ảnh hưởng |
|---|---|---|---|
| **G1** | Công nghệ Gateway (`OPEN-DECISIONS #4`) → ghi `ADR-016` | **Spring Cloud Gateway** (xem §3) | Quyết định module Java, filter, config, test |
| **G2** | Edge/TLS: bật `cloudflared.yaml` (D6/D7) hay dùng Ingress/LB khác? | Chốt hostname + TLS termination trước P2; Gateway vẫn là L7 policy point dù có tunnel | Ảnh hưởng CORS, `AUTH_URL`, redirect URI, public origin |
| **G3** | Phạm vi mTLS | P1: mTLS **BFF ↔ Gateway**; P3: mTLS **Gateway ↔ Service** | Ảnh hưởng certs, Service mesh/NetworkPolicy, secret |
| **G4** | Ngưỡng rate limit | Public register: IP-based (kế thừa `self-registration.rate-limit.max-attempts=5 / 15 phút`); BFF→GW: service-identity + per-user; `/internal/**`: deny từ BFF | Tránh block nhầm luồng OTP/transfer |
| **G5** | Legacy `frontend/src` | Freeze → redirect → retire (không giữ 2 BFF song song vĩnh viễn) | Giảm R2, R12 |
| **G6** | Admin/Teller OIDC clients + audience | Provision `core-banking-admin`, `core-banking-teller` và audience cần thiết | Điều kiện để P0/P2 test đủ 3 channel |
| **G7** | Production K8s provider / secret store (`OPEN #8`, `#11`) | Chọn trước khi lên production; local Minikube dùng Secret hiện có | Ảnh hưởng cert-manager, ExternalSecret, HA |

> Nếu owner chưa chốt G1, **chỉ triển khai được P0** (consolidate BFF, không phụ thuộc gateway).

---

## 3. Lựa chọn công nghệ Gateway (để owner chốt G1)

| Tiêu chí | **Spring Cloud Gateway (PROPOSED)** | Kong Gateway | Envoy / Istio Gateway |
|---|---|---|---|
| Khớp stack hiện tại | Java/Spring Boot 3, cùng `pom.xml`, cùng Keycloak JWKS, `platform-error-contract`, W3C tracing | Lua/Go, hạ tầng riêng | C++/Go, cần mesh/control plane |
| JWT/JWKS + audience per route | Trực tiếp qua Spring Security Resource Server + custom `GatewayFilter` | Plugin `jwt`/`opa`, cấu hình declarative | JWT filter / ext_authz |
| Rate limit | `RequestRateLimiter` + Redis (hoặc in-memory cho local) | Plugin rate-limiting (Redis) | Envoy rate limit service |
| Correlation / Problem pass-through | Dễ giữ `X-Correlation-Id`, `traceparent`, không buffer/đổi body lỗi | Có thể, cần cấu hình plugin cẩn thận | Có thể |
| mTLS / circuit breaker | Spring TLS + Resilience4j | Có plugin | Có sẵn (mTLS mạnh nhất) |
| Vận hành trên Minikube local | `Deployment + Service + ConfigMap` giống 14 service hiện có | Thêm DB/Redis + CRD/ingress controller | Thêm control plane nặng |
| Nhược điểm | Thêm 1 Spring service cần maintain; blocking/reactive mix cần test kỹ | Thêm runtime/ops lạ; plugin license/config | Độ phức tạp vận hành cao nhất cho quy mô hiện tại |

**Khuyến nghị PROPOSED:** `Spring Cloud Gateway` (reactive) làm **module mới `services/api-gateway`** trong `pom.xml`, với cấu hình route dạng `application.yml` + `@ConfigurationProperties`, tái dùng nguyên tắc `JwtDecoder` của ADR-015 (JWKS + issuer + audience + subject). Lý do: ít thêm thành phần hạ tầng nhất cho Minikube/local, đồng nhất ngôn ngữ & testing với 14 service hiện có, dễ kiểm chứng bằng `WebTestClient`. Nếu owner ưu tiên gateway hạ tầng/Ingress-native, chọn Kong và cập nhật ADR-016 tương ứng.

---

## 4. Kiến trúc TO-BE (Mermaid, đánh dấu thành phần mới)

```mermaid
flowchart TB
  subgraph Browser["Browser"]
    IB["Internet Banking :3000"] & AD["Admin Portal :3001"] & TE["Teller Portal :3002"]
  end
  KC["Keycloak IdP<br/>(OIDC + JWKS + client_credentials)"]

  subgraph BFF["Next.js BFF (existing, 3 apps + legacy until P0 retire)"]
    S1["Auth.js session + PKCE<br/>getServerAccessToken()"]
    S2["Same-origin guard + input validate<br/>+ server branch scope injection"]
    S3["Shared server HTTP client (NEW in P0)<br/>API_GATEWAY_BASE_URL, timeout, RFC9457"]
  end

  GW["API Gateway (NEW, P1)<br/>Spring Cloud Gateway :8089<br/>route/audience/JWT, rate-limit,<br/>CORS, correlation, timeout, circuit breaker"]

  subgraph MS["Microservices (existing)"]
    IDP["identity-provisioner :8084"]
    ID["identity-service :8080"]
    ACC["account-service :8085"]
    TR["transfer-service :8085"]
    NT["notification-service :8088"]
    OTHERS["party/branch/corporate/ledger/<br/>payment/audit/reporting"]
  end

  IB & AD & TE -->|OIDC code+PKCE| KC
  IB & AD & TE -->|same-origin /api/*| S1 --> S2 --> S3
  S3 -->|"mTLS + user Bearer JWT<br/>(1 URL: GATEWAY_BASE_URL)"| GW
  GW -->|"/v1/accounts/**"| ACC
  GW -->|"/v1/transfers/internal/**"| TR
  GW -->|"/v1/notifications/**"| NT
  GW -->|"public self-registration (IP rate-limit)"| IDP
  GW -->|"/internal/v1/user-provisioning/** (BFF svc identity)"| IDP
  GW -->|"/v1/identity/**"| ID
  GW -.->|"DENY /internal/** từ BFF; chỉ service mTLS"| OTHERS

  ACC & TR & IDP & OTHERS -->|"client_credentials (existing)"| KC
  ACC & TR -->|"inter-service (existing, trực tiếp hoặc qua GW theo P3)"| OTHERS

  classDef new stroke:#d97706,stroke-width:2px;
  class GW,S3 new;
```

**Luồng request sau P2 (Internet Banking):**
`Browser → /api/accounts (cookie) → BFF (getToken) → API Gateway (JWT + route + rate-limit + correlation) → account-service → Identity/Ledger`.  
**Không đổi:** browser không có token, BFF vẫn inject branch scope, service vẫn tự authorize.

---

## 5. Route & Policy Design (PROPOSED)

### 5.1 Bảng route

| Predicate (path / method) | Upstream | Auth ở Gateway | Rate limit | Ghi chú |
|---|---|---|---|---|
| `POST /v1/user-provisioning/self-registration` | `identity-provisioner:8084` | **Anonymous** (public, OTP là xác thực) | **IP strict** (kế thừa 5/15p + edge) | `/api/register` BFF không gắn JWT; giữ `Idempotency-Key`, `X-Correlation-Id` |
| `POST /v1/user-provisioning/self-registration/*/verify-otp` | `identity-provisioner:8084` | **Anonymous** | **IP strict** | `/api/register/[id]/verify` |
| `GET/POST /v1/accounts/**` | `account-service:8085` | User JWT (aud `account-service`) | Per user + service | Không đổi path; response masked giữ nguyên |
| `POST/GET /v1/transfers/internal/**` | `transfer-service:8085` | User JWT (aud `transfer-service`) | Per user, thấp hơn read | Bắt buộc giữ `Idempotency-Key` nguyên vẹn |
| `GET/POST /v1/notifications/**` | `notification-service:8088` | User JWT (aud `notification-service`) | Per user | |
| `GET /v1/identity/me`, `GET /v1/identity/users` | `identity-service:8080` | User JWT (aud `identity-service`); `/users` chỉ coarse role `core-banking-web:user-directory-reader` | Per user | Business grant vẫn do Identity kiểm tra |
| `GET/POST /internal/v1/user-provisioning/**` | `identity-provisioner:8084` | **Service identity** (BFF client_credentials hoặc mTLS), **KHÔNG** chấp nhận user JWT từ browser | Per service | Admin/Teller BFF dùng đường này |
| `/internal/ledger/**`, `/internal/payments/**`, `/internal/v1/parties/**`, `/internal/v1/branches/**`, `/internal/v1/corporate/**` | các service tương ứng | **DENY mặc định cho BFF**; P3 chỉ cho phép service-to-service có mTLS identity | — | `/internal/**` không được phơi ra edge |
| `/actuator/**`, `/v3/api-docs/**` | — | **DENY** (docs đi qua `api-docs-service` riêng nếu cần) | — | Tránh lộ health/internal info |

### 5.2 Filter chain (thứ tự đề xuất)

1. `CorrelationGatewayFilter`: đọc/generate `X-Correlation-Id`, thêm `traceparent` (W3C), ghi vào response; **không** xóa header của upstream.
2. `Metrics/AccessLogFilter`: log route, status, latency, `correlationId` (không log token/body).
3. `ServiceIdentityFilter`: xác minh BFF ↔ GW (mTLS client cert hoặc service token); gắn `X-BFF-Channel` để phân biệt `internet-banking` / `admin-portal` / `teller-portal`.
4. `Route matching` (path + method allowlist; mặc định deny).
5. `JwtValidationFilter` (cho route user JWT): JWKS từ Keycloak, `iss`, `aud` **đúng audience của service đích**, `sub` non-blank, expiry; **không** parse business role để quyết định grant.
6. `CoarseRouteAuthorizationFilter`: kiểm tra tối đa "route này cho phép channel nào / client nào", **không thay** Identity grants.
7. `RequestRateLimiterFilter` (Redis local/prod; in-memory fallback cho dev): theo IP cho public, theo `sub` hoặc service identity cho private.
8. `CorsGatewayFilter`/edge CORS: chỉ origin đã đăng ký (D6/D7); browser↔BFF vẫn same-origin nên không cần CORS ở đây.
9. `Timeout + CircuitBreaker` (Resilience4j): connect/read có hạn (tham chiếu `2s/3s` hiện có và `10s` BFF); **không retry mù** với POST có `Idempotency-Key`; khi timeout trả `503` RFC 9457 do gateway phát (chỉ cho lỗi của chính gateway, **không** ghi đè lỗi upstream).
10. `Forward`: giữ nguyên `Authorization`, `Idempotency-Key`, `X-Correlation-Id`, `X-Correlation-ID`, `traceparent`, Content-Type; **pass-through** status + body `application/problem+json` (ADR-015).

---

## 6. Chi tiết triển khai theo Phase

### P0 — Consolidate BFF & bịt GAP độc lập (không cần chốt G1)

| Task | File dự kiến thay đổi | Hành động | Acceptance |
|---|---|---|---|
| **T0.1** Shared server HTTP client | `frontend/packages/server-http/` (NEW), `frontend/package.json`, `frontend/tsconfig.json` | Client dùng chung: `validateSecureUrl`, `AbortSignal.timeout`, RFC9457 `readProblem`, `sameOriginMutation`, `no-store`; **không chứa business rule** | Unit test timeout/URL/error; build workspace pass |
| **T0.2** Hardening public register routes | `frontend/apps/internet-banking/src/app/api/register/route.ts`, `.../register/[requestId]/verify/route.ts` | Dùng T0.1; thêm same-origin guard + timeout; **bỏ default `http://localhost:8084`**, bắt buộc `IDENTITY_PROVISIONER_API_BASE_URL`; không trả raw payload lạ | 400/403/503 đúng contract; không còn fetch không timeout |
| **T0.3** Đồng nhất BFF clients | `frontend/apps/internet-banking/src/lib/backend-api.ts`, `frontend/apps/{admin,teller}-portal/src/lib/provisioning-api.ts`, `frontend/src/lib/*-api-core.mjs` | Chuyển sang T0.1 (giữ nguyên hành vi/endpoint) | `npm test`, `npm run lint`, `npm run build` cho cả 3 app |
| **T0.4** Provision OIDC clients Admin/Teller | `deploy/local/keycloak/realm-core-banking.json`, `deploy/local/render-oidc-config.sh`, `deploy/local/check-oidc-alignment.sh` | Thêm client public + PKCE + redirect `http://localhost:300{1,2}/api/auth/callback/keycloak`, post-logout `/login`, audience mappers phù hợp (bao gồm `identity-provisioner` cho provisioning BFF nếu dùng user JWT) | Script render/check pass; đăng nhập được 3 channel (G6) |
| **T0.5** Tách default port trùng | `services/transfer-service/src/main/resources/application.yml`, `services/payment-service/src/main/resources/application.yml` | Đổi default port riêng (PROPOSED: transfer `8087`, payment `8089`) hoặc chốt dokument `SERVER_PORT` | Không còn trùng default port trong `application.yml` |
| **T0.6** Freeze legacy frontend | `frontend/src/**`, edge/doc | Đánh dấu deprecated, không thêm tính năng mới; chuẩn bị redirect sang app mới (G5) | Không còn tính năng mới trên `frontend/src` |

**Ước lượng:** 3–5 ngày làm việc (chưa tính chờ G6).

### P1 — Xây dựng API Gateway (sau khi chốt G1 → `ADR-016`)

| Task | File dự kiến | Hành động | Acceptance |
|---|---|---|---|
| **T1.1** ADR quyết định | `docs/adr/ADR-016-api-gateway.md`, `docs/architecture/OPEN-DECISIONS.md` (mục 4 → RESOLVED) | Ghi lựa chọn, ranh giới trách nhiệm, lý do loại phương án | Owner approve |
| **T1.2** Maven module | `pom.xml`, `services/api-gateway/pom.xml`, `.../GatewayApplication.java` | Spring Cloud Gateway + Security OAuth2 Resource Server + Actuator + Resilience4j + Micrometer | `./mvnw -pl services/api-gateway test` pass |
| **T1.3** Route & config | `services/api-gateway/src/main/resources/application.yml` | Bảng route §5.1, upstream URLs từ env, default-deny, timeout, CORS allowlist | `WebTestClient` test từng route allow/deny |
| **T1.4** Filters | `.../config/{GatewaySecurityConfig,CorrelationFilter,CoarseAuthzFilter,RateLimitConfig,ProblemPassThroughFilter}.java` | Filter chain §5.2; JWKS/issuer/audience/sub; giữ nguyên RFC9457 | Negative test: thiếu JWT/sai audience/hết hạn/over-limit → 401/403/429 đúng format |
| **T1.5** Service identity BFF↔GW | Keycloak client + `services/api-gateway/.../ServiceIdentityFilter.java` | BFF nhận service token (client_credentials) hoặc mTLS cert; **không** lộ secret vào repo | BFF không có identity bị 401 |
| **T1.6** Container & K8s | `services/api-gateway/Dockerfile`, `deploy/kubernetes/local/api-gateway.yaml`, `runtime-config.yaml`, `kustomization.yaml`, `network-policy.yaml` | Deployment `replicas: 2`, probes `/actuator/health/{liveness,readiness}`, resources, `ClusterIP :8089`, NetworkPolicy chỉ cho phép BFF → GW | `kubectl kustomize deploy/kubernetes/local` render pass; pod Ready |
| **T1.7** Dev compose (tùy chọn) | `deploy/local/docker-compose.yml` | Profile `gateway` chạy local với env local; **không** sửa infra đang chạy mặc định | Chạy local được không ảnh hưởng compose hiện tại |

**Ước lượng:** 5–8 ngày làm việc.

### P2 — Dual-run / Cutover BFF → Gateway

| Task | File dự kiến | Hành động | Acceptance |
|---|---|---|---|
| **T2.1** Gateway base URL | `deploy/kubernetes/local/frontend-config.yaml`, `frontend/apps/*/.env.example` | Thêm `API_GATEWAY_BASE_URL=http://api-gateway:8089` (local `http://localhost:8089`); **giữ** env service cũ làm fallback tắt | Config render pass |
| **T2.2** Feature flag trong shared client | `frontend/packages/server-http/` | `BFF_VIA_GATEWAY=true` → gọi 1 URL gateway, path giữ nguyên; `false` → giữ AS-IS | Không đổi route handler nào (chỉ client) |
| **T2.3** Shadow/so sánh | gateway access log + BFF log | So sánh status, `correlationId`, latency, error `code` giữa direct và gateway trên 6 luồng mẫu | 0 khác biệt về status/body business |
| **T2.4** Cutover từng channel | `internet-banking.yaml`, `admin-portal.yaml`, `teller-portal.yaml` | Bật flag channel đầu tiên (Internet Banking), theo dõi 401/403/429/503, rồi Admin → Teller | Tất cả luồng E2E pass; rollback = tắt flag |
| **T2.5** Retire legacy BFF | `deploy/kubernetes/local/kustomization.yaml` + edge (G5) | Chuyển traffic legacy `frontend/src` sang `internet-banking`, sau đó xóa route BFF cũ | Không còn 2 BFF cùng client `core-banking-web` |

**Ước lượng:** 3–5 ngày + thời gian quan sát.

### P3 — Siết internal & HA

| Task | Hành động | Acceptance |
|---|---|---|
| **T3.1** mTLS Gateway ↔ Service (G3) | Cert nội bộ (cert-manager/Secret), Spring TLS trên service, gateway `HttpClient` với client cert | Service từ chối kết nối không có cert |
| **T3.2** NetworkPolicy theo label | Siết `default-deny-ingress` + allow cụ thể: chỉ gateway + service owner được gọi `/internal/**` | Test từ pod không được phép → timeout/deny |
| **T3.3** Token exchange / thu hẹp audience (G7 liên quan) | Đánh giá gateway đổi audience rộng → audience hẹp cho inter-service (không tự áp nếu phá vỡ ADR-015) | Audience trong JWT khớp đúng service đích |
| **T3.4** HA & resilience | `replicas ≥ 2` cho 3 BFF + gateway; readiness/liveness; circuit breaker bulkhead theo route; dashboard metrics/tracing | Rollback/chaos cơ bản không mất channel |

**Ước lượng:** 3–5 ngày.

### P4 — Mở rộng (sau ổn định)

Thêm channel/service mới chỉ cần: OIDC client riêng + BFF channel-specific + 1 route config trên Gateway; **không sửa URL trong từng BFF**.

---

## 7. Test & Validation Plan

| Nhóm | Lệnh / cách | Phạm vi bắt buộc |
|---|---|---|
| Gateway unit/route | `./mvnw -pl services/api-gateway test` (`WebTestClient`) | allow/deny route, JWT sai issuer/audience/expired, thiếu `Idempotency-Key` forwarded, rate limit 429, RFC9457 pass-through không đổi `code`/`correlationId`, timeout không retry POST |
| BFF workspace | `cd frontend && npm test && npm run lint && npm run build && npm run typecheck:*` | register/verify, accounts, balance, transfers, notifications, provisioning |
| Backend regression | `./mvnw -pl services/account-service,services/transfer-service,services/identity-service,services/identity-provisioner,services/ledger-service,services/notification-service test` | Đảm bảo không đổi behavior khi chuyển qua gateway |
| K8s render | `kubectl kustomize deploy/kubernetes/local` | Không lỗi YAML/ConfigMap/Secret ref |
| E2E smoke (thủ công, read + có kiểm soát) | Luồng: đăng ký + OTP → đăng nhập Keycloak → `/api/accounts` → `/api/accounts/{id}/balance` → `/api/transfers/internal` (có `Idempotency-Key`, `PROCESSING`/`SETTLED`) → notifications → Admin/Teller provisioning GET | Kiểm tra `X-Correlation-Id` xuyên BFF→GW→Service |
| Rollback drill | Tắt `BFF_VIA_GATEWAY`, revert `kustomization.yaml`, `kubectl apply -k` | Traffic về AS-IS trong < 5 phút, không mất dữ liệu |

> **Không** chạy migration DB, **không** gọi request ghi dữ liệu thật ngoài môi trường local được phép, **không** restart/stop service đang chạy khi chưa có lệnh.

---

## 8. Rủi ro triển khai & giảm thiểu

| Rủi ro | Evidence/nguyên nhân | Giảm thiểu |
|---|---|---|
| JWT audience mismatch chặn luồng sau cutover | Realm `core-banking-web` có 4 audience mapper; route gateway yêu cầu audience đúng service đích | Kiểm tra audience mapping trước P2; dual-run + flag theo channel |
| Gateway làm mất `Idempotency-Key` / `X-Correlation-Id` | Transfer/provisioner phụ thuộc 2 header này | Test filter forward header; WebTestClient assert |
| Gateway ghi đè lỗi RFC9457 | ADR-015 loại bỏ "Gateway absorbs errors" | Filter chỉ pass-through; test so sánh body upstream vs response gateway |
| Public registration bị rate-limit kép | Provisioner đã có IP rate-limit; gateway thêm limit | Chọn một nguồn chính hoặc cộng dồn có chủ đích; test OTP 5 lần/15p |
| Gateway thành SPO / tăng latency | Thêm 1 hop; `replicas: 1` là mặc định hiện tại | `replicas ≥ 2` ngay từ P1, timeout/circuit breaker, metric p95 |
| Admin/Teller chưa đăng nhập được | Realm import chưa có 2 client | Bắt buộc hoàn thành T0.4 trước khi cutover 2 portal |
| Legacy frontend vẫn gọi trực tiếp service | `frontend/src/lib/*-api.ts` | T2.5 retire trước khi siết NetworkPolicy P3.2 |
| BFF vẫn giữ nhiều service URL sau P1 | `frontend-config.yaml` | Đến P2 mới đổi sang `API_GATEWAY_BASE_URL`; P1 chưa thay đổi BFF |

---

## 9. Danh sách file dự kiến (tổng hợp, chưa tạo/trừ plan này)

**Mới:** `docs/adr/ADR-016-api-gateway.md`, `frontend/packages/server-http/**`, `services/api-gateway/**`, `deploy/kubernetes/local/api-gateway.yaml`.  
**Sửa (khi được duyệt):** `pom.xml`, `deploy/kubernetes/local/{kustomization,runtime-config,frontend-config,network-policy,internet-banking,admin-portal,teller-portal}.yaml`, `deploy/local/{docker-compose.yml,keycloak/realm-core-banking.json,render-oidc-config.sh,check-oidc-alignment.sh}`, `docs/architecture/OPEN-DECISIONS.md`, `frontend/apps/internet-banking/src/app/api/register/**`, `frontend/apps/internet-banking/src/lib/backend-api.ts`, `frontend/apps/{admin,teller}-portal/src/lib/provisioning-api.ts`, `services/{transfer,payment}-service/src/main/resources/application.yml`.

---

## 10. Trạng thái hiện tại

- **Đã có:** `docs/audits/api-architecture-audit.md` (AS-IS + so sánh A/B/C), plan này (`PROPOSED`).
- **Chưa làm:** mọi task T0.x–T3.x, mọi thay đổi source/config/deployment; chưa chốt G1–G7.
- **Bước tiếp theo khi bạn duyệt:** chốt G1 (và các gate liên quan) → tôi ghi `ADR-016` → bắt đầu **P0** trước (rủi ro thấp, không phụ thuộc gateway) → sau đó P1.
