# Cloudflare Tunnel Specification (TO-BE)

> **Trạng thái:** DESIGN (read-only). Không tạo Tunnel, không đổi DNS, không cấu hình Cloudflare Access, không lưu token.
> **Placeholder hostname** (không phải DNS thật): `internet.example.com`, `admin.example.com`, `teller.example.com`, `api.example.com`, `auth.example.com`.

## 1) AS-IS evidence
- `deploy/kubernetes/local/`: **không có Ingress**, không có `IngressClass`, mọi Service là `ClusterIP`.
- `deploy/local/keycloak/realm-core-banking.json`: client `core-banking-web` (publicClient + PKCE S256) có `redirectUris`/`webOrigins`/post-logout **chỉ `http://localhost:3000`**; **chưa có client cho admin-portal/teller-portal**.
- `frontend/apps/*/src/auth.ts` + `frontend/packages/auth-utils/src/secure-url.mjs`: `AUTH_KEYCLOAK_ISSUER` và `AUTH_URL` **bắt buộc HTTPS** trừ loopback khi `NODE_ENV=production`; `useSecureCookies = isProduction`; cookie `sameSite: "lax"`, `secure: isProduction`.
- `deploy/local/docker-compose.yml:58`: `KC_HOSTNAME=http://localhost:${KEYCLOAK_HOST_PORT:-8180}`; `runtime-config.yaml`: `KEYCLOAK_ISSUER_URI=http://keycloak:8180/realms/core-banking`.
- Trong shell audit: `cloudflared` **NOT_FOUND**; Cloudflare account/zone/tunnel/domain **UNKNOWN**.
- 3 frontend apps **chưa có Dockerfile/manifest** → chưa có đối tượng để tunnel.

## 2) Phạm vi public surface (nguyên tắc tối thiểu)

| Hostname placeholder | Đích TO-BE | Public? | Bảo vệ | Lý do |
|---|---|---|---|---|
| `internet.example.com` | `internet-banking` Service (ClusterIP, port 3000) | Có | HTTPS + Cloudflare WAF + Access tùy chính sách (thường không Access cho customer) | Demo customer-facing |
| `admin.example.com` | `admin-portal` Service (ClusterIP, port 3001) | Có | **Bắt buộc Cloudflare Access** (email/IdP + allowed group) | Quản trị nhạy cảm |
| `teller.example.com` | `teller-portal` Service (ClusterIP, port 3002) | Có | **Bắt buộc Cloudflare Access** (allowed group) | Giao dịch ngân quỹ |
| `api.example.com` | Optional: API Gateway / BFF | **Mặc định KHÔNG public** | Chỉ bật nếu có use-case cụ thể được duyệt | Backend APIs đã đi qua Next.js route handlers; tránh mở diện tấn công |
| `auth.example.com` | Optional: Keycloak **realm endpoints only** | **Cần quyết định** | Không tunnel `/admin/`, `/realms/master/console`, quản trị | Xem mục 5 (OIDC browser flow) |

**TUYỆT ĐỐI KHÔNG đưa qua Tunnel:** PostgreSQL (5432), Kafka (9092/9094), Redis (nếu có), Kafka UI, Mailpit, Keycloak Admin Console, `/actuator/*`, Kubernetes API, Minikube node port. Dùng **ingress danh sách hostname tường minh**, không dùng wildcard `*.<domain>` tránh lộ service nội bộ.

## 3) So sánh vị trí chạy `cloudflared`

| | **Model A: `cloudflared` NGOÀI cluster** (host / Docker Compose / máy Developer) | **Model B: `cloudflared` TRONG cluster** (Deployment + remotely-managed Tunnel) |
|---|---|---|
| Cách kết nối | `cloudflared tunnel` → public hostname → `localhost:<NodePort|host port|minikube tunnel IP>` → Service | `cloudflared` Deployment với `TUNNEL_TOKEN` → public hostname → **ClusterIP** trực tiếp |
| Yêu cầu mạng | Phải mở NodePort/host port trên máy local (rủi ro lộ port) | **Chỉ outbound TCP 7844/443** tới Cloudflare; không mở inbound port nào |
| Secret | Tunnel credentials file trên host (ngoài Git) | `TUNNEL_TOKEN` trong K8s Secret (ngoài Git), inject qua `secretKeyRef` |
| Độ phức tạp K8s | Thấp (không đổi manifest nhiều, nhưng cần NodePort/LoadBalancer) | Thêm Deployment + Secret + `imagePull`/config; routing khai báo trên Cloudflare dashboard |
| Phù hợp Minikube local | Cần `minikube tunnel` hoặc NodePort (dễ lộ port host) | **Rất phù hợp**: Minikube Docker driver có outboundInternet |
| Quy mô | 1 connector phục vụ nhiều cluster/host | Gắn chặt 1 cluster ↔ 1 tunnel (có thể chạy replicas ≥2 nếu cần HA) |
| Rủi ro chính | Port host bị quét/public; phụ thuộc process trên host | Token trong cluster cần RBAC/Secret hygiene; phụ thuộc cluster up |

### **Khuyến nghị: Model B (trong cluster, remotely-managed Tunnel)**
Lý do: (1) **outbound-only**, không mở bất kỳ cổng inbound nào trên máy Developer; (2) route thẳng tới `ClusterIP` frontend, không cần NodePort/`minikube tunnel`; (3) cấu hình hostname/routing tập trung trên Cloudflare dashboard, dễ audit; (4) token được quản lý như mọi K8s Secret khác và không nằm trong Git/image.

**Chọn Model A chỉ khi:** Developer muốn không đưa token vào cluster, hoặc dùng chung 1 connector trên host cho nhiều môi trường local, hoặc chưa sẵn sàng thêm workload vào Minikube.

### Luồng Model B
```mermaid
flowchart TD
    Browser[Browser] --> CF[Cloudflare Edge\nTLS + WAF + Access]
    CF -->|outbound tunnel\nTCP 7844| CD[cloudflared Deployment\nnamespace: core-banking\nTUNNEL_TOKEN Secret]
    CD -->|ClusterIP| IB[internet-banking:3000]
    CD -->|ClusterIP| AP[admin-portal:3001]
    CD -->|ClusterIP| TP[teller-portal:3002]
    CF -.->|optional, quyết định| AUTH[auth.example.com\nKeycloak realm endpoints only]
    IB --> BE[Backend services\nClusterIP nội bộ]
    AP --> BE
    TP --> BE
```

> **Ingress có cần không?** Với Model B, `cloudflared` có thể route trực tiếp tới `ClusterIP` Service (theo hướng dẫn Kubernetes chính thức của Cloudflare) → **không bắt buộc Ingress** cho public traffic. `minikube addons enable ingress` chỉ cần nếu muốn test hostname locally qua `/etc/hosts` + `minikube ip`; nếu bật, chỉ allow frontend Services và không expose backend/actuator.

## 4) Cấu hình Tunnel (TO-BE, KHÔNG áp dụng)
- Tạo remotely-managed Tunnel trong Cloudflare account của Developer; cấu hình Public Hostnames trong dashboard (không lưu `config.yml` chứa hostname/token trong Git).
- `cloudflared` Deployment: image pin tag/digest, `args: ["tunnel", "--no-autoupdate", "run"]`, env `TUNNEL_TOKEN` từ Secret `cloudflare-tunnel-token`, `resources` nhỏ (xem [`resource-optimization.md`](./resource-optimization.md)), `securityContext` non-root, không mount Docker socket, không RBAC đặc quyền (`automountServiceAccountToken: false`).
- DNS: Cloudflare tự tạo CNAME cho public hostname tới `<tunnel-id>.cfargotunnel.com` — **chỉ Developer thao tác trên dashboard**, không commit DNS record, không đổi DNS ngoài phạm vi duyệt.
- Kiểm tra kết nối: outbound TCP `7844` (và `443`) từ máy local tới Cloudflare phải không bị firewall chặn (Cloudflare Connectivity pre-checks).
- Secret: lưu `TUNNEL_TOKEN` trong GitHub Actions Secret (`CLOUDFLARE_TUNNEL_TOKEN`) hoặc tạo tay trong K8s; **không** trong Git, Dockerfile, image, log; rotate ngay nếu nghi ngờ lộ.

## 5) Cloudflare Access ↔ OAuth2/OIDC ↔ Auth.js (điểm mấu chốt)

```mermaid
sequenceDiagram
    autonumber
    participant B as Browser
    participant AC as Cloudflare Access
    participant T as cloudflared → Next.js
    participant KC as Keycloak (qua HTTPS public/auth host)
    B->>AC: GET https://admin.example.com
    AC->>B: Access login (nếu chưa có CF_Authorization JWT)
    B->>AC: Xác thực AccessIdP
    AC->>B: Set CF_Authorization cookie (domain admin.example.com)
    AC->>T: Forward request
    T->>B: Auth.js redirect tới Keycloak authorize
    B->>KC: /realms/core-banking/protocol/openid-connect/auth
    KC->>B: Redirect về AUTH_URL/api/auth/callback/keycloak
    B->>T: Callback + code → token exchange
    T->>B: Set app.authjs.session-token (Secure, SameSite=Lax)
```

### Tác động cần xử lý (GAP / UNKNOWN)
| Hạng mục | AS-IS | TO-BE / rủi ro |
|---|---|---|
| `AUTH_URL`, `AUTH_KEYCLOAK_ISSUER` | `http://localhost:*`, `http://localhost:8180/...` | Phải là **HTTPS public**; `validateSecureUrl` ném lỗi nếu HTTP khi `NODE_ENV=production` |
| `useSecureCookies`, `sameSite` | `true`/`lax` khi production | Ổn cho cùng-site top-level OAuth redirect; nếu Access + app + auth nằm khác subdomain cần test lại cookie `CF_Authorization` vs `*.authjs.session-token` |
| Keycloak `redirectUris`/`webOrigins`/`post.logout.uri` | Chỉ `http://localhost:3000` | Phải bổ sung `https://internet.example.com/*` (và tương ứng admin/teller nếu dùng Auth.js), **không giữ localhost** cho public demo; đồng thời `KC_HOSTNAME`/issuer phải khớp URL mà browser gọi |
| Keycloak client cho admin/teller | Chưa có | Cần tạo client riêng (hoặc tách bằng Access + service identity) |
| Hai lớp xác thực (Access + OIDC) | Chưa có | Nếu Access dùng **Keycloak làm IdP** và Auth.js cũng dùng Keycloak → có thể bị redirect loop/`redirect_uri` lệch; cần chọn 1 trong 2 mô hình rõ ràng: **(a) Access chỉ làm lớp gate + Auth.js OIDC tới Keycloak công khai có kiểm soát**, hoặc **(b) Access là IdP chính, app tin vào header/JWT Access** (cần đổi code → không nằm trong phạm vi design này) |
| Keycloak public reachability | Chỉ `localhost:8180` trong Compose | Nếu chọn (a), browser phải tới được Keycloak issuer qua HTTPS (`auth.example.com`) **chỉ realm endpoints**, tuyệt đối không public `/admin` console; hoặc giữ nguyên `localhost` và **không** demo public login được → cần Developer quyết định |

> **Khuyến nghị tạm thời:** giữ Cloudflare Access làm lớp bảo vệ bắt buộc cho `admin`/`teller`, và làm rõ quyết định (a)/(b) + `auth.example.com` **trước Phase 5**. Không tự ý public Keycloak Admin Console hay tự đổi realm config.

## 6) Security controls
- Explicit hostname allowlist trong Tunnel; không wildcard; không route tới `*:5432`, `*:9092`, `*:8080..8089` actuator hay Kafka UI.
- Cloudflare Access policies theo group/email; `internet.example.com` có thể không Access nhưng bật WAF + rate limiting + bot fight mode (tùy duyệt).
- TLS ở Edge → Tunnel → origin: đặt `originServerName`/`noTLSVerify` cẩn trọng; nếu kết nối `cloudflared → ClusterIP` là HTTP trong cluster, đảm bảo chỉ nội bộ cluster mới gọi trực tiếp Service (`NetworkPolicy`).
- **Đã chuẩn bị (chưa bật):** `deploy/kubernetes/local/cloudflared-network-policy.yaml` siết egress của `cloudflared` tới đúng DNS + 3 frontend ClusterIP (3000/3001/3002) + Cloudflare edge (UDP 7844, TCP 7844/443); **không** mở egress tới Postgres/Kafka/backend/actuator. Nếu bật optional `auth.example.com`, đích là `http://keycloak:8180` (Service `ExternalName` → `host.minikube.internal:8180`) và phải bổ sung `ipBlock` tường minh cho IP host tại thời điểm apply. NetworkPolicy **không lọc path**: chặn `/admin/*`, `/realms/master/*` phải cấu hình trên Cloudflare dashboard. Kiểm tra bằng `bash deploy/local/check-tunnel-scope.sh`.
- `LOCAL_DEV_ALLOW_HTTP: "true"` trong `runtime-config.yaml` là cấu hình local dev; **không** coi là cấu hình production và cần rà soát khi dùng public hostname (đặc biệt JWT issuer/Secure cookie).
- Không log `CF_Authorization` JWT hay `TUNNEL_TOKEN`.

## 7) Responsibilities
| Thành phần | Trách nhiệm |
|---|---|
| Developer (Cloudflare dashboard) | Tạo Tunnel, cấu hình Public Hostnames, DNS, Access policies, lưu token vào GitHub Secrets |
| GitHub Actions Secret | Lưu `CLOUDFLARE_TUNNEL_TOKEN` (không vào Git) |
| `cloudflared` Deployment | Duy trì outbound connection, forward theo hostname tới ClusterIP |
| K8s NetworkPolicy | Chỉ cho phép `cloudflared` → frontend Services; chặn mọi path nhạy cảm |
| Frontend apps | Cấu hình `AUTH_URL`, `AUTH_KEYCLOAK_ISSUER`, `AUTH_SECRET`, redirectUris khớp HTTPS public |

## 8) Risks & Checklist
| Rủi ro | Giảm thiểu |
|---|---|
| Lộ Admin/Teller ra Internet | Access policy bắt buộc + test 401/403 khi bỏ token |
| OIDC redirect loop / issuer mismatch | Quyết định (a)/(b), đổi `KC_HOSTNAME` + `redirectUris` + `AUTH_*` đồng bộ, smoke login từng portal |
| Token lộ trong Git/image/log | Secret Only, rotation, gitleaks CI |
| Tunnel chạy nhưng route nhầm tới backend | Explicit hostname map + curl smoke từ public hostname + NetworkPolicy |
| Firewall chặn 7844 | Connectivity pre-check trước phát hành |

**Checklist duyệt trước Phase 5**
- [ ] Developer có Cloudflare account/zone/domain và duyệt danh sách hostname.
- [ ] Chọn Model B (khuyến nghị) hay Model A.
- [ ] Chọn mô hình Access + OIDC (a) hay (b); xác nhận có public `auth.example.com` hay không.
- [ ] Xác nhận `api.example.com` có bật hay không (mặc định: không).
- [ ] Xác nhận chính sách Access cho Admin/Teller (email/group/IdP).

**Acceptance Criteria**
- [ ] `https://internet.example.com`, `https://admin.example.com`, `https://teller.example.com` phản hồi đúng app; `curl` tới mọi backend/actuator/Kafka UI/Postgres qua hostname bị từ chối (404/Access deny).
- [ ] Admin/Teller yêu cầu Access xác thực trước khi thấy giao diện.
- [ ] Đăng nhập/logout Auth.js thành công từ public hostname (không `InvalidSecureUrlError`, không redirect loop).
- [ ] Không có inbound port mở trên host; `cloudflared` chỉ outbound; không có token trong repo/image/logs.
