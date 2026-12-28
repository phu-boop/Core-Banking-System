#!/usr/bin/env bash
# Render (CHỈ ra file local, KHÔNG apply/đổi cluster/DNS/Keycloak) bộ cấu hình OIDC
# đồng nhất cho D7/D10 từ một origin HTTPS duy nhất.
#
# Usage:
#   bash deploy/local/render-oidc-config.sh https://auth.example.com [out-dir]
#
# Output:
#   oidc-env.txt              - biến cần đặt ở Compose/K8s/Frontend
#   runtime-config-patch.json - merge patch cho ConfigMap core-banking-runtime
#   frontend-config-patch.json - merge patch cho ConfigMap core-banking-frontend
#   realm-clients.json        - 3 client mẫu cho Keycloak (review + import thủ công)
#   cloudflare-public-hosts.json - gợi ý Public Hostnames (KHÔNG tự áp dụng)
set -euo pipefail

if [[ $# -lt 1 || $# -gt 2 ]]; then
  echo "Usage: $0 <https-keycloak-public-origin> [out-dir]" >&2
  echo "Example: $0 https://auth.example.com /tmp/opencode/oidc" >&2
  exit 2
fi

auth_origin="${1%/}"
out_dir="${2:-/tmp/opencode/oidc}"
if [[ ! "$auth_origin" =~ ^https://[A-Za-z0-9.-]+(:[0-9]+)?$ ]]; then
  echo "::error::Origin must be HTTPS without path or credentials: $auth_origin" >&2
  exit 2
fi
if [[ "$auth_origin" == *"localhost"* || "$auth_origin" == *"127.0.0.1"* ]]; then
  echo "::error::Use a real public HTTPS hostname, not loopback." >&2
  exit 2
fi

internet_url="${INTERNET_BANKING_URL:-https://internet.example.com}"
admin_url="${ADMIN_PORTAL_URL:-https://admin.example.com}"
teller_url="${TELLER_PORTAL_URL:-https://teller.example.com}"
issuer="${auth_origin}/realms/core-banking"
mkdir -p "$out_dir"

cat > "$out_dir/oidc-env.txt" <<EOF
# D7/D10: đặt các giá trị này ĐỒNG BỘ ở mọi nơi; không lưu secret trong Git.
KC_HOSTNAME=${auth_origin}
KEYCLOAK_ISSUER_URI=${issuer}
KEYCLOAK_JWK_SET_URI=${issuer}/protocol/openid-connect/certs
KEYCLOAK_TOKEN_URI=${issuer}/protocol/openid-connect/token
AUTH_KEYCLOAK_ISSUER=${issuer}
AUTH_URL(internet-banking)=${internet_url}
AUTH_URL(admin-portal)=${admin_url}
AUTH_URL(teller-portal)=${teller_url}
LOCAL_DEV_ALLOW_HTTP=false

# Áp dụng thủ công (sau khi duyệt D7):
# kubectl patch configmap core-banking-runtime -n core-banking --type merge -p "\$(cat runtime-config-patch.json)"
# kubectl patch configmap core-banking-frontend -n core-banking --type merge -p "\$(cat frontend-config-patch.json)"
# kubectl set env deployment/internet-banking AUTH_URL=${internet_url} -n core-banking
# kubectl set env deployment/admin-portal AUTH_URL=${admin_url} -n core-banking
# kubectl set env deployment/teller-portal AUTH_URL=${teller_url} -n core-banking
EOF

python3 - "$out_dir" "$issuer" "$internet_url" "$admin_url" "$teller_url" <<'PY'
import json, os, sys
out_dir, issuer, internet_url, admin_url, teller_url = sys.argv[1:6]

# Merge patch: chỉ đổi các khoá này, KHÔNG ghi đè toàn bộ data của ConfigMap.
patches = {
    "runtime-config-patch.json": {
        "data": {
            "KEYCLOAK_ISSUER_URI": issuer,
            "KEYCLOAK_JWK_SET_URI": issuer + "/protocol/openid-connect/certs",
            "KEYCLOAK_TOKEN_URI": issuer + "/protocol/openid-connect/token",
            "LOCAL_DEV_ALLOW_HTTP": "false",
        }
    },
    "frontend-config-patch.json": {"data": {"AUTH_KEYCLOAK_ISSUER": issuer}},
}
for name, patch in patches.items():
    with open(os.path.join(out_dir, name), "w", encoding="utf-8") as f:
        json.dump(patch, f, indent=2, ensure_ascii=False)
        f.write("\n")

def client(client_id, app_url):
    base = app_url.rstrip("/")
    return {
        "clientId": client_id,
        "enabled": True,
        "publicClient": True,
        "standardFlowEnabled": True,
        "directAccessGrantsEnabled": False,
        "serviceAccountsEnabled": False,
        "attributes": {"pkce.code.challenge.method": "S256", "post.logout.redirect.uris": base + "/login"},
        "redirectUris": [base + "/api/auth/callback/keycloak"],
        "webOrigins": [base],
    }

realm = {
    "_note": "TÀI LIỆU MẪU - KHÔNG tự import. Chỉ bổ sung 3 client này vào realm core-banking qua Keycloak Admin sau khi Developer duyệt D7; KHÔNG xoá client service hiện có, KHÔNG public /admin.",
    "realm": "core-banking",
    "issuer": issuer,
    "clients": [
        client("core-banking-web", internet_url),
        client("core-banking-admin", admin_url),
        client("core-banking-teller", teller_url),
    ],
}
with open(os.path.join(out_dir, "realm-clients.json"), "w", encoding="utf-8") as f:
    json.dump(realm, f, indent=2, ensure_ascii=False)
    f.write("\n")

hosts = {
    "_note": "GỢI Ý CHO DASHBOARD CLOUDFLARE - KHÔNG tự áp dụng. auth host chỉ realm endpoints; KHÔNG route /admin, /realms/master, /actuator.",
    "public_hostnames": [
        {"hostname": "internet.example.com", "service": "http://internet-banking:3000"},
        {"hostname": "admin.example.com", "service": "http://admin-portal:3001", "access": "required"},
        {"hostname": "teller.example.com", "service": "http://teller-portal:3002", "access": "required"},
        {"hostname": "auth.example.com", "service": "http://keycloak:8180",
         "rule": "Chỉ /realms/core-banking/*; chặn /admin/*, /realms/master/* (ExternalName keycloak:8180 -> host.minikube.internal)"},
    ],
}
with open(os.path.join(out_dir, "cloudflare-public-hosts.json"), "w", encoding="utf-8") as f:
    json.dump(hosts, f, indent=2, ensure_ascii=False)
    f.write("\n")
PY

echo "Rendered OIDC alignment files in ${out_dir}"
echo "Review before applying; no cluster/Keycloak/Cloudflare changes were made."
