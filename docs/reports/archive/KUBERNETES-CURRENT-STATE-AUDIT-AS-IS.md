# Kubernetes Current State Audit (AS-IS)

## 1) Phạm vi & phương pháp
- Đọc toàn bộ `deploy/kubernetes/` (17 files), `deploy/local/` (Compose, env example, setup script, Postgres init, Keycloak realm), `services/*/Dockerfile`, `services/*/pom.xml`, `services/*/src/main/resources/application.yml`, `.github/workflows/ci.yml`, frontend env/auth config.
- Không chạy `kubectl apply`, `minikube start`, `docker build`, migration hay thay đổi file.

## 2) Tổng quan manifest `deploy/kubernetes/local/`
`kustomization.yaml` gồm: `runtime-config.yaml`, `external-infrastructure.yaml` + 12 Deployment/Service cặp:
`identity-service` (8080), `party-service` (8081), `branch-service` (8082), `corporate-service` (8083), `account-service` (8085), `transfer-service` (8085), `ledger-service` (8086), `payment-service` (8086), `audit-service` (8087), `notification-service` (8088), `reporting-service` (8088), `api-docs-service` (8090).

| Hạng mục được yêu cầu audit | AS-IS Evidence | Đánh giá |
|---|---|---|
| Deployments / Services | 12 Deployment + 12 `ClusterIP` Service (`deploy/kubernetes/local/*.yaml`) | Có cho 12 backend service; **không có frontend service/deployment** |
| ConfigMap | `core-banking-runtime` (`runtime-config.yaml`) inject qua `envFrom` | Có; chứa URL nội bộ + `LOCAL_DEV_ALLOW_HTTP: "true"` |
| Secret references | 16 `secretKeyRef` trong 12 manifest (xem mục 4) | **GAP:** 3 secret thiếu trong setup script; không có rendered Secret trong Git (đúng) |
| PersistentVolumes / PVC | Không có `PersistentVolume`/`PersistentVolumeClaim` nào trong `deploy/kubernetes/` | Persistent data nằm ở Docker Compose volume `postgres-data` (`deploy/local/docker-compose.yml:38`) |
| Ingress | Không có `Ingress`/IngressClass | GAP cho public routing; hiện tại chỉ ClusterIP |
| NetworkPolicy | Không có | GAP: mọi pod trong cùng namespace có thể talk tới mọi pod/ExternalName |
| Resource requests/limits | Không có trong 12 Deployment | GAP: scheduler không có baseline, rủi ro OOM/CPU contention trên máy ít RAM |
| Startup / Liveness / Readiness probes | Đều có ở 12 Deployment: `/actuator/health/liveness` (startup 5s × 24; liveness 10s), `/actuator/health/readiness` (5s) | Tốt; chưa có `timeoutSeconds`/`successThreshold` tường minh |
| ServiceAccount / RBAC | Không có `serviceAccountName`, `ServiceAccount`, `Role`, `ClusterRole`, `RoleBinding` | Dùng `default` SA; GAP least-privilege |
| Namespace strategy | Không khai báo `metadata.namespace`; `deploy/local/setup-minikube-local.sh` tạo secret ở `--namespace default` và `kubectl apply -k` không chỉ định namespace | Tất cả vào `default`; GAP tách namespace |
| imagePullSecrets | Không có | GAP nếu dùng GHCR private |
| SecurityContext | `runAsNonRoot: true`, `runAsUser: 10001`, `allowPrivilegeEscalation: false`, `capabilities.drop: ["ALL"]` ở cả 12 Deployment; Dockerfiles có `USER 10001`/`10001:10001` | Tốt (trừ `party-service` Dockerfile không có `EXPOSE`) |

## 3) Đối chiếu Dockerfile ↔ Kubernetes image references

| Service | Dockerfile | Jar được copy (prebuilt?) | K8s image | K8s port / Dockerfile EXPOSE | Ghi chú |
|---|:---:|---|---|---|---|
| identity-service | Có | `COPY target/identity-service.jar` | `core-banking/identity-service:ci` | 8080 / 8080 | `finalName` khớp (`pom.xml:81`) |
| party-service | Có | `COPY target/party-service.jar app.jar` | `core-banking/party-service:ci` | 8081 / **không có EXPOSE** | Không có `-XX:MaxRAMPercentage` |
| branch-service | Có | prebuilt | `core-banking/branch-service:ci` | 8082 / **8080** | EXPOSE lệch (chỉ mang tính tài liệu) |
| corporate-service | Có | prebuilt | `core-banking/corporate-service:ci` | 8083 / **8080** | EXPOSE lệch |
| account-service | Có | prebuilt | `core-banking/account-service:ci` | 8085 / 8085 | — |
| ledger-service | Có | prebuilt | `core-banking/ledger-service:ci` | 8086 / 8086 | — |
| transfer-service | Có | prebuilt | `core-banking/transfer-service:ci` | 8085 / 8085 | — |
| payment-service | Có | prebuilt | `core-banking/payment-service:ci` | 8086 / 8086 | — |
| audit-service | Có | prebuilt | `core-banking/audit-service:ci` | 8087 / 8087 | — |
| notification-service | Có | prebuilt | `core-banking/notification-service:ci` | 8088 / 8088 | — |
| reporting-service | Có | prebuilt | `core-banking/reporting-service:ci` | 8088 / 8088 | — |
| api-docs-service | Có | prebuilt | `core-banking/api-docs-service:ci` | 8090 / 8090 | — |
| **identity-provisioner** | **KHÔNG** | N/A | **KHÔNG** | N/A | Có trong reactor `pom.xml:17`, có integration tests, **không có K8s manifest** |
| **service-template** | Có | prebuilt | **KHÔNG** | 8080 | Template, không phải workload (`deploy/kubernetes/README.md`) |
| **frontend: internet-banking / admin-portal / teller-portal** | **KHÔNG có Dockerfile** | N/A | **KHÔNG có K8s manifest** | 3000/3001/3002 theo `.env.example` | Chưa thể deploy lên K8s |

**Kết luận Docker/GHCR:**
- **Tất cả 13 Dockerfile hiện tại copy JAR prebuilt** (`COPY target/<service>.jar`), không tự build từ source → không đáp ứng một mình GHCR build-from-source, không có multi-stage, không có `.dockerignore`, base image `eclipse-temurin:21-jre` không pin digest.
- `image: core-banking/<service>:ci` + `imagePullPolicy: IfNotPresent`: phù hợp với `minikube image load` local (**AS-IS**), **không phù hợp** để pull từ GHCR (thiếu registry prefix, tag mutable `:ci`, thiếu `imagePullSecrets`).
- `deploy/local/setup-minikube-local.sh:68-74` build 12 image `:ci` rồi `minikube image load`; không build `identity-provisioner`.

## 4) ConfigMap, Secret injection & biến môi trường
- `core-banking-runtime` (`runtime-config.yaml`): Keycloak issuer/JWKS/token `http://keycloak:8180/realms/core-banking`, `KAFKA_BOOTSTRAP_SERVERS: kafka:9094`, `LOCAL_DEV_ALLOW_HTTP: "true"`, URL nội bộ `http://<service>:<port>` (không có `localhost`).
- Mỗi service inject `SERVER_PORT`, `<SVC>_DATASOURCE_URL=jdbc:postgresql://postgres:5432/core_banking` + credentials qua `secretKeyRef`, `*_TOKEN_AUDIENCE`; một số có client credentials (account→ledger, corporate→party, transfer→corporate, transfer→ledger); notification có thêm `NOTIFICATION_SERVICE_MIGRATOR_PASSWORD`, `NOTIFICATION_SECURITY_ALLOW_HTTP=true`, `NOTIFICATION_KAFKA_ENABLED=true`.
- **Secret được tham chiếu nhưng KHÔNG được tạo bởi `setup-minikube-local.sh`:**
  1. `account-service-ledger-client-credentials` (`account-service.yaml:42`)
  2. `transfer-service-ledger-client-credentials` (`transfer-service.yaml:52`)
  3. `notification-service-migrator-credentials` (`notification-service.yaml:40`)
  → Pod sẽ kẹt `CreateContainerConfigError` nếu không tạo thủ công (UNKNOWN: đã tạo tay trên máy Developer chưa).
- Biến `.env.example` có `ACCOUNT_PARTY_CLIENT_SECRET`, `IDENTITY_PROVISIONER_*` nhưng không thấy dùng trong local K8s manifests (chỉ local dev/provisioner).

## 5) Networking: localhost dependency & khả năng giao tiếp trong K8s
- **ExternalName shim** (`external-infrastructure.yaml`): `postgres`, `keycloak`, `kafka` → `host.minikube.internal` ports 5432/8180/9094. Đây là điểm phụ thuộc **Minikube Docker driver trên Linux** (`host.minikube.internal` trỏ tới host, nơi Docker Compose publish cổng); **không tự động hoạt động trên K3d/Kind** (cần đổi cấu hình hạ tầng).
- **Kafka listener mismatch (rủi ro AS-IS):** `deploy/local/docker-compose.yml:80` `KAFKA_ADVERTISED_LISTENERS` có `EXTERNAL://localhost:9092` và `INTERNAL://kafka:29092`, trong khi `runtime-config.yaml` dùng `kafka:9094` và `external-infrastructure.yaml` map `kafka → host.minikube.internal:9094`. Compose chỉ publish `9092:9092`, **không publish 9094** → cần Developer xác nhận cách Kafka được expose trên host (UNKNOWN / NEED VERIFICATION); hiện tại dễ gây lỗi kết nối Kafka từ pod.
- **Keycloak hostname mismatch:** `deploy/local/docker-compose.yml:58` `KC_HOSTNAME=http://localhost:8180`; K8s pods dùng `http://keycloak:8180/...` → token `iss` có thể là `http://localhost:8180` trong khi backend validate `KEYCLOAK_ISSUER_URI=http://keycloak:8180/...` → risk `iss` mismatch (cần kiểm chứng thực tế).
- **localhost defaults trong source (chỉ fallback, nhưng cần override đầy đủ trong K8s):**
  - `services/api-docs-service/src/main/resources/application.yml:21-30` fallback `http://localhost:8080..8088` — `runtime-config.yaml` đã override tất cả URL OpenAPI.
  - `services/transfer-service/src/main/resources/application.yml:58,63` fallback `http://localhost:8083`, `http://localhost:8086` — `runtime-config.yaml` đã override.
  - `services/notification-service/src/main/resources/application.yml:54` fallback `http://localhost:8080` — đã override.
  - `services/identity-provisioner/src/main/resources/application.yml:40-42,53,57` fallback localhost (service chưa deploy K8s).
  - Backend service-to-service URLs trong `runtime-config.yaml` dùng DNS K8s → **giao tiếp nội bộ khả thi** miễn là ExternalName/infra đúng.
- **Frontend chưa có config K8s:** `.env.example` của 3 app đều dùng `http://localhost:*` và `AUTH_KEYCLOAK_ISSUER=http://localhost:8180/realms/core-banking`; `frontend/packages/auth-utils/src/secure-url.mjs` chặn HTTP issuer khi `NODE_ENV=production`.

## 6) Persistent data & nguy cơ mất dữ liệu
- **Postgres:** `postgres-data` named volume trong `deploy/local/docker-compose.yml:38,127`, nằm ngoài Minikube; dữ liệu sống qua `minikube delete/start` **miễn là không** `docker compose down -v` hoặc xoá volume. Init script `10-create-service-roles.sh` chỉ chạy lần đầu khi DB trống (`/docker-entrypoint-initdb.d`).
- **Keycloak:** DB riêng `keycloak` trên cùng Postgres → cũng nằm trong `postgres-data`.
- **Kafka:** **không có volume** trong compose → mất topic/offset khi xoá/recreate container Kafka (dữ liệu event/outbox không bền vững).
- **Redis:** Context đề cập Redis, nhưng **không có bằng chứng** Redis trong `deploy/local/docker-compose.yml`, `deploy/kubernetes/`, hay `.github/workflows/ci.yml` → **UNKNOWN / GAP** (không giả định đã tồn tại).
- **K8s cluster itself:** không có PV/PVC; không lưu state trong pod. Rủi ro chính là thao tác xoá Docker Compose volume hoặc thay đổi cấu hình init role làm mất/mismatch schema.

## 7) Khả năng deploy thực tế AS-IS
| Nhóm | Deploy được ngay? | Lý do |
|---|---|---|
| 12 backend services | **Có điều kiện** (bằng script `setup-minikube-local.sh` + minikube image load + 3 secret bổ sung + kiểm chứng Kafka/Keycloak) | Có Deployment/Service/probes/config, nhưng thiếu 3 secret, resource limits, Ingress, và phụ thuộc `host.minikube.internal` |
| `identity-provisioner` | **Không** | Thiếu Dockerfile + manifest; có trong Maven reactor |
| 3 Frontend apps | **Không** | Thiếu Dockerfile + manifest + env cấu hình K8s + Keycloak clients admin/teller |
| Public HTTPS | **Không** | Chưa có Ingress/Tunnel; hiện chỉ ClusterIP |

## 8) GAP / UNKNOWN tổng hợp
**GAP**
1. Thiếu Dockerfile & K8s manifest cho 3 frontend apps; thiếu cho `identity-provisioner` (nếu deploy).
2. Thiếu 3 Kubernetes Secret referenced; thiếu imagePullSecrets cho GHCR; manifests dùng `:ci` + `IfNotPresent`.
3. Thiếu Ingress, NetworkPolicy, Resource requests/limits, namespace tách, ServiceAccount/RBAC.
4. Kafka advertised listener/compose port mismatch (`kafka:9094` vs `EXTERNAL://localhost:9092`), Keycloak `KC_HOSTNAME=localhost` vs `keycloak:8180`.
5. Không có Redis evidence; không có PV/PVC trong cluster; Kafka không có volume.
6. CI chưa cover frontend/audit/reporting/identity-provisioner; chưa publish GHCR.

**UNKNOWN / NEED VERIFICATION**
- Trên máy Developer: Minikube đã cài/chạy chưa? 3 secret kia đã tạo thủ công chưa? Kafka thực tế listen cổng nào từ host?
- Redis có được dùng ở môi trường nào không (repo chưa có)?
- `identity-provisioner` có cần deploy runtime không?
- Frontend deploy bằng K8s/container hay nền tảng khác?
