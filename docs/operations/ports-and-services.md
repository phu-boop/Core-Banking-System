# Port Registry — Core Banking System

Tài liệu này là **nguồn tham chiếu duy nhất (Single Source of Truth)** cho toàn bộ port trong **Core Banking System**, áp dụng thống nhất giữa **Local Development**, **Docker / Docker Compose**, và **Kubernetes / Minikube**.

**Status:** PARTIALLY IMPLEMENTED. Service defaults below are source/configuration evidence, not proof that processes or a Kubernetes cluster are currently running. **Verified:** 2027-01-03.

---

## 1. Port Registry chính thức

### 1.1 Backend Microservices (Spring Boot)

Tất cả microservice đều dùng `HTTP` (TLS kết thúc tại lớp edge/tunnel ở môi trường public), expose `/actuator/health/liveness` và `/actuator/health/readiness` trên cùng HTTP port (`SERVER_PORT`). Không có port `management.server.port` tách riêng.

| Service | Host Port (Local) | Container Port (`EXPOSE`) | K8s Service Port (`ClusterIP`) | NodePort / Ingress | Protocol | Exposure | Purpose |
|---|---:|---:|---:|---|---|---|----|
| **Identity Service** (`identity-service`) | `8080` | `8080` | `8080` | Không (`ClusterIP` nội bộ) | HTTP | Internal | OIDC Principal, identity mapping, authorization grants, read-only directory |
| **Party Service** (`party-service`) | `8081` | `8081` | `8081` | Không (`ClusterIP` nội bộ) | HTTP | Internal | Master data Party / Customer profile |
| **Branch Service** (`branch-service`) | `8082` | `8082` | `8082` | Không (`ClusterIP` nội bộ) | HTTP | Internal | Danh mục chi nhánh và branch authorization |
| **Corporate Service** (`corporate-service`) | `8083` | `8083` | `8083` | Không (`ClusterIP` nội bộ) | HTTP | Internal | Organization, Membership, Mandate, Maker–Checker approval |
| **Identity Provisioner** (`identity-provisioner`) | `8084` | `8084` | `8084` | Không (`ClusterIP` nội bộ) | HTTP | Internal / Public BFF-proxied (`/v1/user-provisioning/self-registration/**`) | User provisioning, retail seed CLI, self-registration & OTP |
| **Account Service** (`account-service`) | `8085` | `8085` | `8085` | Không (`ClusterIP` nội bộ) | HTTP | Internal | Account lifecycle, balances, eligibility |
| **Ledger Service** (`ledger-service`) | `8086` | `8086` | `8086` | Không (`ClusterIP` nội bộ) | HTTP | Internal | Double-entry journal & balance posting (VND) |
| **Audit Service** (`audit-service`) | `8087` | `8087` | `8087` | Không (`ClusterIP` nội bộ) | HTTP | Internal | Centralized audit records & query API |
| **Notification Service** (`notification-service`) | `8088` | `8088` | `8088` | Không (`ClusterIP` nội bộ) | HTTP | Internal | Notification inbox, Kafka consumer & SMTP/delivery outbox |
| **API Docs Service** (`api-docs-service`) | `8090` | `8090` | `8090` | `port-forward 18090:8090` trong `k8s-smoke.sh` | HTTP | Internal / Dev-only | OpenAPI specification proxy & Swagger UI aggregator |
| **Transfer Service** (`transfer-service`) | `8091` | `8091` | `8091` | Không (`ClusterIP` nội bộ) | HTTP | Internal | Retail internal & corporate transfer orchestration |
| **Payment Service** (`payment-service`) | `8092` | `8092` | `8092` | Không (`ClusterIP` nội bộ) | HTTP | Internal | External/interbank payment boundary & reconciliation |
| **Reporting Service** (`reporting-service`) | `8093` | `8093` | `8093` | Không (`ClusterIP` nội bộ) | HTTP | Internal | Reporting queries & export jobs |
| **Cash Service** (`cash-service`) | `8094` | `8094` | — (no local manifest) | N/A (not configured) | HTTP | Internal; local Kubernetes deployment UNVERIFIED / absent from repository manifests | Teller cash deposit, withdrawal, receipt & history |
| **Service Template** (`service-template`) | `8080` *(mẫu)* | `8080` *(mẫu)* | N/A | N/A | HTTP | Template only | Scaffolding mẫu cho service mới (không chạy chung runtime với `identity-service`) |

> **Source status (2027-01-03):** 14 runtime Spring services, including `identity-provisioner` and `cash-service`, have distinct default ports in their application configuration; `service-template` is excluded. This does not establish live availability. The local Kubernetes overlay contains manifests for 13 backend workloads but no `cash-service` Deployment/Service. The frontend ConfigMap points `CASH_SERVICE_BASE_URL` to `cash-service:8094`, so Cash connectivity in that overlay is UNVERIFIED and not supported by a matching service manifest.

---

### 1.2 Frontend & BFF Applications (Next.js)

Ba ứng dụng Next.js đóng vai trò **Public-facing UI + Server-side BFF** (không chạy API Gateway riêng). Browser chỉ gọi cùng origin (`/api/**`); mọi gọi xuống backend microservice đều đi server-to-server qua biến `*_API_BASE_URL`.

| Application | Host Port (Local) | Container Port (`EXPOSE`) | K8s Service Port (`ClusterIP`) | Public Access (Cloudflare Tunnel / Local) | Protocol | Exposure | Purpose |
|---|---:|---:|---:|---|---|---|---|
| **Internet Banking** (`internet-banking`) | `3000` | `3000` | `3000` | `http://localhost:3000` / `https://internet.example.com` (via `cloudflared` Model B) | HTTP (HTTPS at edge) | Public-facing | Cổng khách hàng cá nhân (đăng ký, accounts, transfers, notifications) |
| **Admin Portal** (`admin-portal`) | `3001` | `3001` | `3001` | `http://localhost:3001` / `https://admin.example.com` (via `cloudflared` + Access) | HTTP (HTTPS at edge) | Public-facing (Access-gated) | Cổng quản trị (user provisioning approvals/admin) |
| **Teller Portal** (`teller-portal`) | `3002` | `3002` | `3002` | `http://localhost:3002` / `https://teller.example.com` (via `cloudflared` + Access) | HTTP (HTTPS at edge) | Public-facing (Access-gated) | Cổng giao dịch viên (provisioning requests) |

---

### 1.3 Infrastructure, Broker, Identity & Planned Components

| Component | Host Port (Local) | Container Port | K8s Service Port | Protocol | Exposure | Purpose |
|---|---:|---:|---:|---|---|---|
| **PostgreSQL** (`postgres` 17.12) | `5432` | `5432` | `5432` (`ExternalName` → `host.minikube.internal`) | TCP / PostgreSQL | Internal only | CSDL `core_banking` (schema riêng theo service) và `keycloak` |
| **Keycloak** (`keycloak` 26.1.3) | `8180` | `8080` *(HTTP)* / `9000` *(management health)* | `8180` (`ExternalName` → `host.minikube.internal`) | HTTP (HTTPS at edge) | Public realm endpoints (`/realms/core-banking/**`); `/admin/**` internal only | OIDC Identity Provider & user management |
| **Kafka** (`kafka` 3.9.0 KRaft) | `9092` (`EXTERNAL`), `9094` (`EXTERNAL_HOST` for Minikube) | `29092` (`INTERNAL`), `9092`, `9094`, `9093` (`CONTROLLER`) | `9094` (`ExternalName` → `host.minikube.internal`) | PLAINTEXT (Kafka) | Internal only | Event broker (`banking.transfer.events.v1`, `banking.user-registration.otp.v1`) |
| **Kafka UI** (`kafka-ui`) | `8089` | `8080` | N/A *(Compose only)* | HTTP | Local Dev only | Giao diện xem topic/message Kafka |
| **Mailpit** (`mailpit` SMTP) | `1025` | `1025` | N/A *(Compose only)* | SMTP | Local Dev only | Local SMTP catcher cho OTP email & Keycloak `execute-actions-email` |
| **Mailpit** (`mailpit` Web UI) | `8025` | `8025` | N/A *(Compose only)* | HTTP | Local Dev only | Xem email local (`http://localhost:8025`) |
| **Redis** | *N/A (`6379` reserved)* | *N/A* | *N/A* | RESP/TCP | Chưa triển khai | Optional cache theo `BANKING_ARCHITECTURE.md` (không phải balance source) |
| **API Gateway** | *OPEN (`8089` từng đề xuất)* | *N/A* | *N/A* | HTTP | Chưa triển khai | Công nghệ đang `OPEN` (`OPEN-DECISIONS.md`). **Lưu ý:** `8089` hiện đang dùng cho `kafka-ui` ở local Docker Compose; nếu triển khai API Gateway cần chuyển `kafka-ui` hoặc chọn port khác (vd `8089` cho Gateway và dời `kafka-ui` sang `8099`). |

---

## 2. Sơ đồ kết nối giữa các service

```mermaid
flowchart LR
    Browser["Browser"] -->|3000 / 3001 / 3002| FE
    Browser -->|8180 OIDC Auth| KC

    subgraph FE["Next.js Apps / BFF"]
        IB["internet-banking :3000"]
        ADM["admin-portal :3001"]
        TEL["teller-portal :3002"]
    end

    IB -->|8085| ACC["account-service :8085"]
    IB -->|8091| TRF["transfer-service :8091"]
    IB -->|8088| NOTIF["notification-service :8088"]
    IB -->|8084| PROV["identity-provisioner :8084"]
    ADM -->|8084| PROV
    TEL -->|8084| PROV

    ACC -->|8080| ID["identity-service :8080"]
    ACC -->|8081| PTY["party-service :8081"]
    ACC -->|8086| LDG["ledger-service :8086"]

    PTY -->|8080| ID
    BR["branch-service :8082"] -->|8080| ID
    CORP["corporate-service :8083"] -->|8080| ID
    CORP -->|8081| PTY

    TRF -->|8080| ID
    TRF -->|8085| ACC
    TRF -->|8083| CORP
    TRF -->|8086| LDG
    TRF -->|8092| PAY["payment-service :8092"]
    TRF -->|9092 / 9094 Kafka| KAFKA["Kafka :9092 / :9094"]

    PROV -->|8081| PTY
    PROV -->|8082| BR
    PROV -->|8085| ACC
    PROV -->|8180 Admin API| KC["Keycloak :8180"]
    PROV -->|9092 / 9094 Kafka| KAFKA

    NOTIF -->|8080| ID
    NOTIF -->|9092 / 9094 Kafka| KAFKA
    NOTIF -->|1025 SMTP| MAIL["Mailpit :1025 / :8025"]
    KC -->|1025 SMTP| MAIL

    CASH["cash-service :8094"] -->|8085| ACC
    CASH -->|8086| LDG
    DOCS["api-docs-service :8090"] -->|"12 configured /v3/api-docs sources"| SVC_ALL["Core Services"]
    SVC_ALL -->|5432| PG["PostgreSQL :5432"]
```

---

## 3. Phân biệt Local, Docker và Kubernetes Ports

| Thành phần / Kết nối | Local Host (`mvnw spring-boot:run`, `next dev`) | Docker Compose (`deploy/local/docker-compose.yml`) | Kubernetes / Minikube (`deploy/kubernetes/local/`) |
|---|---|---|---|
| **Backend Spring Boot** | `http://localhost:<PORT>` (source defaults `8080..8094`, with gaps) | Chưa chạy trong Compose; Dockerfile `EXPOSE <PORT>` trùng khớp | Local manifests cover 13 backend workloads; `cash-service` is not manifested. Cluster runtime state is UNVERIFIED. |
| **Frontend Next.js** | `http://localhost:3000..3002` gọi backend `http://localhost:<PORT>` | Dockerfile `PORT=3000..3002`, `EXPOSE 3000..3002` | `ClusterIP :3000..3002`, gọi backend qua `http://<service-name>:<PORT>` (`frontend-config.yaml`) |
| **PostgreSQL** | `localhost:5432` | Container `postgres:5432` (host publish `5432:5432`) | `postgres:5432` (`ExternalName` → `host.minikube.internal`) |
| **Keycloak** | `http://localhost:8180/realms/core-banking` | Container `8080` → host `8180:8080`; health `9000` | `http://keycloak:8180/...` (`ExternalName` → `host.minikube.internal`) |
| **Kafka** | `localhost:9092` (`EXTERNAL`) | `INTERNAL://kafka:29092`, `EXTERNAL://localhost:9092`, `EXTERNAL_HOST://host.minikube.internal:9094` | `kafka:9094` (`ExternalName` → `host.minikube.internal`) |
| **Mailpit** | SMTP `localhost:1025`, UI `http://localhost:8025` | `1025:1025`, `8025:8025`; Keycloak trong Docker dùng `mailpit:1025` | Dùng chung Mailpit từ Docker host nếu cần test |
| **API Docs Smoke** | `http://localhost:8090` | `EXPOSE 8090` | `kubectl port-forward deployment/api-docs-service 18090:8090` |

### Biến môi trường kết nối giữa các service

| Env Var | Local Default (`application*.yml` / `.env.example`) | Kubernetes Value (`runtime-config.yaml` / `frontend-config.yaml`) |
|---|---|---|
| `IDENTITY_SERVICE_BASE_URL` | `http://localhost:8080` | `http://identity-service:8080` |
| `NOTIFICATION_IDENTITY_BASE_URL` | `http://localhost:8080` | `http://identity-service:8080` |
| `TRANSFER_IDENTITY_BASE_URL` | `${IDENTITY_SERVICE_BASE_URL:http://localhost:8080}` | Kế thừa `IDENTITY_SERVICE_BASE_URL` |
| `PARTY_SERVICE_BASE_URL` | `http://localhost:8081` | `http://party-service:8081` |
| `BRANCH_SERVICE_BASE_URL` | `http://localhost:8082` | `http://branch-service:8082` |
| `CORPORATE_APPROVAL_BASE_URL` | `http://localhost:8083` | `http://corporate-service:8083` |
| `IDENTITY_PROVISIONER_API_BASE_URL` | `http://localhost:8084` | `http://identity-provisioner:8084` |
| `ACCOUNT_SERVICE_BASE_URL` | `http://localhost:8085` | `http://account-service:8085` |
| `ACCOUNT_API_BASE_URL` | `http://localhost:8085` | `http://account-service:8085` |
| `LEDGER_BASE_URL` | `http://localhost:8086` | `http://ledger-service:8086` |
| `NOTIFICATION_API_BASE_URL` | `http://localhost:8088` | `http://notification-service:8088` |
| `TRANSFER_API_BASE_URL` | `http://localhost:8091` | `http://transfer-service:8091` |
| `PAYMENT_BASE_URL` | `http://localhost:8092` | `http://payment-service:8092` |
| `KEYCLOAK_ADMIN_API_BASE_URL` | `http://localhost:8180` | `http://keycloak:8180` |
| `*_OPENAPI_URL` | `http://localhost:<PORT>/v3/api-docs` | `http://<service-name>:<PORT>/v3/api-docs` |

---

## 4. Quy tắc đặt port cho service mới

1. **Dải port chuẩn:**
   - **Backend microservices:** `8080–8099` (tránh `8089` đang dùng cho `kafka-ui` và dự phòng API Gateway). Source defaults currently extend through `8094`; after checking the registry, the next unassigned default is `8095`.
   - **Frontend web apps:** `3000–3009` (hiện đã cấp `3000–3002`, app mới bắt đầu từ `3003`).
   - **Infrastructure / Dev tools:** giữ nguyên port chuẩn hoặc vùng `81xx` / `90xx` / `10xx` (không đặt trùng dải `8080–8099`).
2. **Nguyên tắc 1:1 xuyên suốt môi trường:**
   - Cùng một service phải giữ **cùng số port** ở:
     1. `services/<svc>/src/main/resources/application.yml` (`server.port: ${SERVER_PORT:<PORT>}`)
     2. `services/<svc>/Dockerfile` (`EXPOSE <PORT>`)
     3. `services/<svc>/.env.example` (và `.env` local)
     4. `deploy/kubernetes/local/<svc>.yaml` (`SERVER_PORT`, `containerPort`, `Service.spec.ports[].port`)
     5. `deploy/kubernetes/local/runtime-config.yaml` / `frontend-config.yaml` và `.vscode/tasks.json`
3. **Không đặt `SERVER_PORT` dùng chung ở file `.env` gốc:**
   - Mọi Spring Boot service đều import `./.env[.properties]` trước `./services/<svc>/.env[.properties]`. Đặt `SERVER_PORT` ở root `.env` dễ gây ghi đè sai nếu thiếu trong `.env` của service con.
4. **Không hardcode port khác với default của service sở hữu:**
   - Nếu caller cần fallback local, luôn tham chiếu biến môi trường chuẩn (vd `ACCOUNT_SERVICE_BASE_URL`, `PAYMENT_BASE_URL`) và khớp đúng port trong bảng §1.
5. **Cập nhật tài liệu bắt buộc:**
   - Mọi service hoặc port mới phải đăng ký tại `docs/operations/ports-and-services.md` và `deploy/kubernetes/README.md` trước khi merge PR.

---

## 5. Hướng dẫn kiểm tra process đang chiếm port

### Trên Linux Host
```bash
# Kiểm tra toàn bộ port của Core Banking System đang listen
ss -tlnp | grep -E ':(300[0-9]|5432|6379|8025|808[0-9]|809[0-9]|8180|909[0-9]|1025)\b'

# Kiểm tra một port cụ thể (ví dụ 8091)
ss -tlnp 'sport = :8091'
# hoặc dùng lsof
lsof -iTCP:8091 -sTCP:LISTEN -P -n

# Xem command line đầy đủ của PID đang giữ port
ps -fp <PID>
```

### Trong Docker Compose
```bash
docker compose -f deploy/local/docker-compose.yml ps
docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"
```

### Trong Kubernetes / Minikube
```bash
kubectl get svc -n core-banking
kubectl get endpoints -n core-banking
```

---

## 6. Hướng dẫn xử lý port conflict

1. **Xác định chính xác chủ sở hữu trước khi dừng process:**
   - Chạy `ps -fp <PID>` hoặc `docker ps` để chắc chắn process đang chiếm port thuộc service nào (tránh kill nhầm database, IDE, hoặc container hạ tầng).
2. **Nếu trùng do tiến trình dev cũ còn sót:**
   - Dùng Ctrl+C trong terminal VS Code Task tương ứng, hoặc `kill <PID>` đúng tiến trình Java/Next.js cũ rồi khởi chạy lại task.
3. **Nếu trùng port giữa hai service trong cấu hình:**
   - Đối chiếu bảng §1 để xác định service sở hữu chính thức.
   - Kiểm tra xem `SERVER_PORT` trong `services/<svc>/.env`, `.env` gốc, hoặc `.vscode/tasks.json` có đang override sai không.
4. **Nếu xung đột với `kafka-ui` (`8089`) hoặc ứng dụng ngoài hệ thống:**
   - Override tạm biến env trong `deploy/local/.env` (ví dụ `KAFKA_UI_HOST_PORT=8099`, `POSTGRES_HOST_PORT=5433`, `KEYCLOAK_HOST_PORT=8181`) mà không cần sửa port nội bộ container.
5. **Nếu test hoặc smoke check trên K8s (`k8s-smoke.sh`):**
   - Dùng port-forward ở dải tạm `18xxx` (như `18090:8090`) để không đụng port local dev `8090`.
