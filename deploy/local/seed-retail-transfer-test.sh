#!/usr/bin/env bash
set -euo pipefail

if [[ "${SEED_TARGET_ENVIRONMENT:-}" != "local" ]]; then
  echo "Refusing to seed: set SEED_TARGET_ENVIRONMENT=local." >&2
  exit 2
fi

issuer="${KEYCLOAK_ISSUER_URI:-http://localhost:8180/realms/core-banking}"
api_url="${IDENTITY_PROVISIONER_API_URL:-http://localhost:8084}"
case "$issuer" in
  http://localhost:8180/realms/core-banking|http://127.0.0.1:8180/realms/core-banking|https://localhost:8180/realms/core-banking|https://127.0.0.1:8180/realms/core-banking) ;;
  *)
    echo "Refusing to seed: KEYCLOAK_ISSUER_URI must target local core-banking Keycloak." >&2
    exit 2
    ;;
esac
case "$api_url" in
  http://localhost:8084|http://127.0.0.1:8084|https://localhost:8084|https://127.0.0.1:8084) ;;
  *)
    echo "Refusing to seed: IDENTITY_PROVISIONER_API_URL must target the local provisioner." >&2
    exit 2
    ;;
esac

if [[ $# -ne 1 || ! "$1" =~ ^[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}$ ]]; then
  echo "Usage: SEED_TARGET_ENVIRONMENT=local $0 RETAIL_SEED_RUN_UUID" >&2
  exit 2
fi

cli_jar="tools/identity-provisioner-cli/target/identity-provisioner-cli.jar"
if [[ ! -f "$cli_jar" ]]; then
  echo "CLI not found. Build it first with: ./mvnw -f tools/identity-provisioner-cli/pom.xml package" >&2
  exit 2
fi

exec java -jar "$cli_jar" \
  --issuer "$issuer" \
  --api-url "$api_url" \
  retail-seed secondary-account "$1"
