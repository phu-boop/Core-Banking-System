#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
local_dir="$repo_root/deploy/local"
env_file="$local_dir/.env"

if [[ ! -f "$env_file" ]]; then
  cp "$local_dir/.env.example" "$env_file"
  for key in \
    POSTGRES_SUPERUSER_PASSWORD KEYCLOAK_ADMIN_PASSWORD KEYCLOAK_DB_PASSWORD \
    IDENTITY_SERVICE_MIGRATOR_PASSWORD IDENTITY_SERVICE_APP_PASSWORD \
    PARTY_SERVICE_MIGRATOR_PASSWORD PARTY_SERVICE_APP_PASSWORD \
    BRANCH_SERVICE_MIGRATOR_PASSWORD BRANCH_SERVICE_APP_PASSWORD \
    CORPORATE_SERVICE_MIGRATOR_PASSWORD CORPORATE_SERVICE_APP_PASSWORD \
    ACCOUNT_SERVICE_MIGRATOR_PASSWORD ACCOUNT_SERVICE_APP_PASSWORD \
    LEDGER_SERVICE_MIGRATOR_PASSWORD LEDGER_SERVICE_APP_PASSWORD \
    TRANSFER_SERVICE_MIGRATOR_PASSWORD TRANSFER_SERVICE_APP_PASSWORD \
    PAYMENT_SERVICE_MIGRATOR_PASSWORD PAYMENT_SERVICE_APP_PASSWORD \
    AUDIT_SERVICE_MIGRATOR_PASSWORD AUDIT_SERVICE_APP_PASSWORD \
    NOTIFICATION_SERVICE_MIGRATOR_PASSWORD NOTIFICATION_SERVICE_APP_PASSWORD \
    REPORTING_SERVICE_MIGRATOR_PASSWORD REPORTING_SERVICE_APP_PASSWORD; do
    value="$(openssl rand -base64 32 | tr -d '/+=')"
    sed -i "s|^${key}=.*|${key}=${value}|" "$env_file"
  done
fi

docker compose --env-file "$env_file" -f "$local_dir/docker-compose.yml" up -d
docker compose --env-file "$env_file" -f "$local_dir/docker-compose.yml" ps

if ! minikube status >/dev/null 2>&1; then
  minikube start
fi

set -a
source "$env_file"
set +a

NAMESPACE="core-banking"
kubectl create namespace "$NAMESPACE" --dry-run=client -o yaml | kubectl apply -f -

create_db_secret() {
  local service="$1"
  local env_prefix="$(printf '%s' "$service" | tr '[:lower:]' '[:upper:]')"
  local app_password_var="${env_prefix}_SERVICE_APP_PASSWORD"
  local username="${service}_service_app"
  local password="${!app_password_var}"
  kubectl create secret generic "${service}-service-db-credentials" \
    --namespace "$NAMESPACE" \
    --from-literal=username="$username" \
    --from-literal=password="$password" \
    --dry-run=client -o yaml | kubectl apply -f -
}

create_migrator_secret() {
  local service="$1"
  local env_prefix="$(printf '%s' "$service" | tr '[:lower:]' '[:upper:]')"
  local migrator_password_var="${env_prefix}_SERVICE_MIGRATOR_PASSWORD"
  kubectl create secret generic "${service}-service-migrator-credentials" \
    --namespace "$NAMESPACE" \
    --from-literal=password="${!migrator_password_var}" \
    --dry-run=client -o yaml | kubectl apply -f -
}

for service in identity party branch corporate account ledger transfer payment audit notification reporting; do
  create_db_secret "$service"
  create_migrator_secret "$service"
done

kubectl create secret generic corporate-party-client-credentials \
  --namespace "$NAMESPACE" \
  --from-literal=client-id=corporate-party-client \
  --from-literal=client-secret="$CORPORATE_PARTY_CLIENT_SECRET" \
  --dry-run=client -o yaml | kubectl apply -f -

kubectl create secret generic transfer-corporate-client-credentials \
  --namespace "$NAMESPACE" \
  --from-literal=client-id=transfer-corporate-client \
  --from-literal=client-secret="$TRANSFER_CORPORATE_CLIENT_SECRET" \
  --dry-run=client -o yaml | kubectl apply -f -

kubectl create secret generic account-service-ledger-client-credentials \
  --namespace "$NAMESPACE" \
  --from-literal=client-id="${ACCOUNT_LEDGER_CLIENT_ID:-account-service-ledger-reader}" \
  --from-literal=client-secret="$ACCOUNT_LEDGER_CLIENT_SECRET" \
  --dry-run=client -o yaml | kubectl apply -f -

kubectl create secret generic transfer-service-ledger-client-credentials \
  --namespace "$NAMESPACE" \
  --from-literal=client-id="${TRANSFER_LEDGER_CLIENT_ID:-transfer-service-ledger-writer}" \
  --from-literal=client-secret="$TRANSFER_LEDGER_CLIENT_SECRET" \
  --dry-run=client -o yaml | kubectl apply -f -

kubectl create secret generic identity-provisioner-db-credentials \
  --namespace "$NAMESPACE" \
  --from-literal=password="$IDENTITY_SERVICE_PROVISIONER_PASSWORD" \
  --dry-run=client -o yaml | kubectl apply -f -

# Frontend auth secret (chỉ khi có đủ giá trị; không lưu secret trong Git)
if [[ -n "${FRONTEND_AUTH_SECRET:-}" ]]; then
  kubectl create secret generic frontend-auth-secrets \
    --namespace "$NAMESPACE" \
    --from-literal=auth-secret="$FRONTEND_AUTH_SECRET" \
    --from-literal=transfer_processing_branch_id="${TRANSFER_PROCESSING_BRANCH_ID:-}" \
    --from-literal=user_provisioning_branch_id="${USER_PROVISIONING_BRANCH_ID:-}" \
    --dry-run=client -o yaml | kubectl apply -f -
else
  echo "FRONTEND_AUTH_SECRET not set; skipping frontend-auth-secrets (frontend pods need it)."
fi

# GHCR pull secret (chỉ khi có token; không lưu token trong Git)
if [[ -n "${GHCR_PULL_TOKEN:-}" ]]; then
  : "${GHCR_OWNER:?GHCR_OWNER is required when GHCR_PULL_TOKEN is set}"
  kubectl create secret docker-registry ghcr-pull \
    --namespace "$NAMESPACE" \
    --docker-server=ghcr.io \
    --docker-username="$GHCR_OWNER" \
    --docker-password="$GHCR_PULL_TOKEN" \
    --dry-run=client -o yaml | kubectl apply -f -
else
  echo "GHCR_PULL_TOKEN not set; skipping ghcr-pull Secret (local :ci images only)."
fi

# Cloudflare Tunnel token (Model B) - chỉ tạo khi có token; không lưu trong Git
if [[ -n "${CLOUDFLARE_TUNNEL_TOKEN:-}" ]]; then
  kubectl create secret generic cloudflare-tunnel-token \
    --namespace "$NAMESPACE" \
    --from-literal=token="$CLOUDFLARE_TUNNEL_TOKEN" \
    --dry-run=client -o yaml | kubectl apply -f -
else
  echo "CLOUDFLARE_TUNNEL_TOKEN not set; skipping cloudflare-tunnel-token Secret."
fi

for image in \
  identity-service identity-provisioner party-service branch-service corporate-service \
  account-service ledger-service transfer-service payment-service \
  audit-service notification-service reporting-service api-docs-service; do
  docker build --tag "core-banking/${image}:ci" "$repo_root/services/${image}"
  minikube image load "core-banking/${image}:ci"
done

# Frontend images (opt-in: cần Node/npm trên host và build context = frontend/)
if [[ "${BUILD_FRONTEND_IMAGES:-0}" == "1" ]]; then
  for app in internet-banking admin-portal teller-portal; do
    docker build -f "$repo_root/frontend/apps/${app}/Dockerfile" \
      --tag "core-banking/${app}:ci" "$repo_root/frontend"
    minikube image load "core-banking/${app}:ci"
  done
else
  echo "BUILD_FRONTEND_IMAGES not 1; skipping frontend image build/load."
fi

kubectl apply -k "$repo_root/deploy/kubernetes/local"
kubectl get deployments,services,pods -n "$NAMESPACE"
