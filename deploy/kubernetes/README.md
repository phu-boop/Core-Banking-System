# Kubernetes Deployment Catalog

This directory is the provider-neutral deployment catalog for Phase 8. The local and production provider overlays remain separate decisions.

## Service inventory

| Service | Default HTTP port | Dockerfile | Deployment manifest |
|---|---:|---|---|
| identity-service | 8080 | Available | `local/identity-service.yaml` |
| party-service | 8081 | Available | `local/party-service.yaml` |
| branch-service | 8082 | Available | `local/branch-service.yaml` |
| corporate-service | 8083 | Available | `local/corporate-service.yaml` |
| identity-provisioner | 8084 | Available | `local/identity-provisioner.yaml` |
| account-service | 8085 | Available | `local/account-service.yaml` |
| ledger-service | 8086 | Available | `local/ledger-service.yaml` |
| audit-service | 8087 | Available | `local/audit-service.yaml` |
| notification-service | 8088 | Available | `local/notification-service.yaml` |
| api-docs-service | 8090 | Available | `local/api-docs-service.yaml` |
| transfer-service | 8091 | Available | `local/transfer-service.yaml` |
| payment-service | 8092 | Available | `local/payment-service.yaml` |
| reporting-service | 8093 | Available | `local/reporting-service.yaml` |
| internet-banking | 3000 | Available | `local/internet-banking.yaml` |
| admin-portal | 3001 | Available | `local/admin-portal.yaml` |
| teller-portal | 3002 | Available | `local/teller-portal.yaml` |

`service-template` is a template (`8080` default) and is not a production workload. All runtime services use unique ports across Local Development, Docker, and Kubernetes; see [PORT-REGISTRY.md](../../docs/architecture/PORT-REGISTRY.md).

## Runtime prerequisites

- PostgreSQL with one service-owned schema and least-privilege credentials per service.
- Keycloak/OIDC for services that validate user or service tokens.
- Secret values injected from Kubernetes Secrets in local Minikube. Do not commit rendered Secret manifests or secret values.
- Production external secret provider and workload identity are not selected; see ADR-011.
- Liveness/readiness endpoints: `/actuator/health/liveness` and `/actuator/health/readiness`.

## Local prerequisites

The local overlay expects these existing cluster resources:

- A PostgreSQL service named `postgres`, database `core_banking`, and separate schema-scoped login roles.
- A Keycloak service named `keycloak`, realm `core-banking`.
- The named Kubernetes Secrets listed below.
- Locally built images tagged `core-banking/<service>:ci`.

The PostgreSQL and Keycloak workloads are intentionally not provisioned by this service overlay. Their versions, bootstrap and local credentials must be configured separately.

## Secret references

Create each secret in the same namespace as the workloads. Only the listed keys are required; do not use a shared database role across services.

| Secret name | Required keys |
|---|---|
| `identity-service-db-credentials` | `username`, `password` |
| `party-service-db-credentials` | `username`, `password` |
| `branch-service-db-credentials` | `username`, `password` |
| `corporate-service-db-credentials` | `username`, `password` |
| `account-service-db-credentials` | `username`, `password` |
| `ledger-service-db-credentials` | `username`, `password` |
| `transfer-service-db-credentials` | `username`, `password` |
| `payment-service-db-credentials` | `username`, `password` |
| `audit-service-db-credentials` | `username`, `password` |
| `notification-service-db-credentials` | `username`, `password` |
| `reporting-service-db-credentials` | `username`, `password` |
| `corporate-party-client-credentials` | `client-id`, `client-secret` |
| `transfer-corporate-client-credentials` | `client-id`, `client-secret` |
| `account-service-ledger-client-credentials` | `client-id`, `client-secret` |
| `transfer-service-ledger-client-credentials` | `client-id`, `client-secret` |

Never commit Secret resources or secret values. Provision these through a local secret manager or `kubectl create secret` using ignored local files.

The Account Ledger client must receive the `ledger-service` audience and `ledger-balance-reader` role. The Transfer Ledger client must receive the same audience plus `ledger-journal-writer` and `ledger-journal-reader`. Keep `ledger-journal-reverser` restricted to a separately approved service identity. These Keycloak clients, role assignments, and audience mappers are not created by this Kubernetes overlay.

## Deploy locally

PostgreSQL and Keycloak can run on Docker Compose while Spring services run in Minikube:

```bash
cp deploy/local/.env.example deploy/local/.env
# Replace every replace-with-* password with a local value.
docker compose --env-file deploy/local/.env -f deploy/local/docker-compose.yml up -d
minikube start
kubectl apply -k deploy/kubernetes/local
```

For a repeatable setup that generates missing local passwords, creates Kubernetes DB/client Secrets, builds images and deploys the overlay:

```bash
bash deploy/local/setup-minikube-local.sh
```

Compose exposes PostgreSQL on `localhost:5432` and Keycloak on `localhost:8180`. The Minikube overlay uses `postgres` and `keycloak` ExternalName services to reach the host. The current local HTTP issuer URLs require reconciliation with services that enforce HTTPS before a full local stack can start. Do not use this setup as production configuration.

After a Minikube cluster, PostgreSQL, Keycloak, and the required Secrets are ready:

```bash
for image in \
  identity-service party-service branch-service corporate-service \
  account-service ledger-service transfer-service payment-service \
  audit-service notification-service reporting-service api-docs-service; do
  minikube image load "core-banking/${image}:ci"
done
kubectl apply -k deploy/kubernetes/local
kubectl get deployments,services,pods
```

The API docs UI is available by port-forwarding `api-docs-service` on port 8090.

There is no production overlay yet. Production registry, cluster topology, external secret provider, resource budgets and rollout policy remain owner decisions; this local overlay must not be treated as production-ready.
