#!/usr/bin/env bash
# Read-only: so sánh các nguồn cấu hình OIDC trong repo (AS-IS) và chỉ ra điểm
# chưa đồng nhất trước khi public (D7/D10). Không sửa file, không đụng cluster.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
python3 - "$repo_root" <<'PY'
import json, re, sys, yaml
from pathlib import Path

root = Path(sys.argv[1])
compose = yaml.safe_load((root / "deploy/local/docker-compose.yml").read_text())
runtime = (root / "deploy/kubernetes/local/runtime-config.yaml").read_text()
frontend = (root / "deploy/kubernetes/local/frontend-config.yaml").read_text()
realm = json.loads((root / "deploy/local/keycloak/realm-core-banking.json").read_text())

def expand_defaults(value):
    for _ in range(4):
        value = re.sub(r'\$\{[A-Za-z0-9_]+:-([^{}]*)\}', r'\1', value)
    return value

kc_hostname = expand_defaults(compose["services"]["keycloak"]["environment"]["KC_HOSTNAME"])
runtime_issuer = re.search(r'KEYCLOAK_ISSUER_URI:\s*(\S+)', runtime).group(1)
frontend_issuer = re.search(r'AUTH_KEYCLOAK_ISSUER:\s*(\S+)', frontend).group(1)
local_http = re.search(r'LOCAL_DEV_ALLOW_HTTP:\s*"([^"]+)"', runtime).group(1)
web = next(c for c in realm["clients"] if c["clientId"] == "core-banking-web")
client_ids = [c["clientId"] for c in realm["clients"]]
expected_issuer = kc_hostname.rstrip("/") + "/realms/core-banking"

print("KC_HOSTNAME (Compose):        ", kc_hostname)
print("Expected Keycloak issuer:     ", expected_issuer)
print("KEYCLOAK_ISSUER_URI (K8s):    ", runtime_issuer)
print("AUTH_KEYCLOAK_ISSUER (K8s):   ", frontend_issuer)
print("LOCAL_DEV_ALLOW_HTTP (K8s):   ", local_http)
print("Web client redirectUris:      ", web["redirectUris"])
print("Configured frontend clients:  ", [c for c in client_ids if c.startswith("core-banking-")])

issues = []
if runtime_issuer != expected_issuer:
    issues.append(f"Backend issuer ({runtime_issuer}) != Keycloak KC_HOSTNAME issuer ({expected_issuer})")
if frontend_issuer != expected_issuer:
    issues.append(f"Frontend issuer ({frontend_issuer}) != Keycloak KC_HOSTNAME issuer ({expected_issuer})")
for client in ("core-banking-admin", "core-banking-teller"):
    if client not in client_ids:
        issues.append(f"Realm client missing: {client}")
for uri in web["redirectUris"]:
    if not uri.startswith("https://"):
        issues.append(f"Web redirectUri is not HTTPS: {uri}")
if local_http == "true" and expected_issuer.startswith("https://"):
    issues.append("LOCAL_DEV_ALLOW_HTTP=true while public HTTPS issuer is configured")

print()
if issues:
    print("GAP / cần xử lý (chưa đồng nhất hoặc vẫn cấu hình local dev):")
    for i in issues:
        print(" -", i)
    print("\nGợi ý render cấu hình đồng nhất (không tự áp dụng):")
    print("   bash deploy/local/render-oidc-config.sh https://auth.<domain> /tmp/opencode/oidc")
else:
    print("OIDC alignment OK (local dev hoặc public đã đồng bộ).")
PY
