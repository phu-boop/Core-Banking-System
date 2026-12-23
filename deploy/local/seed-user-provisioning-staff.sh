#!/usr/bin/env bash
# =============================================================================
# seed-user-provisioning-staff.sh
#
# Seed 3 Keycloak users + DB identity mappings + authorization_grant BRANCH cho
# chức năng User Provisioning (staff-assisted onboarding).
#
# Actors được tạo:
#   teller-01     → BANK_TELLER, có user-provisioning:request trên chi nhánh HO
#   manager-01    → BRANCH_MANAGER, có user-provisioning:approve trên chi nhánh HO
#   iam-operator  → identity-provisioner-cli role "operator" (IAM back-office)
#
# Yêu cầu:
#   - Keycloak đang chạy tại $KEYCLOAK_HOST (mặc định localhost:8180)
#   - PostgreSQL đang chạy, có thể kết nối bằng $IDENTITY_MIGRATOR_CONN
#   - curl, jq đã cài đặt
#   - Identity migrations (V1–V16) đã chạy
#
# Cách dùng:
#   IDENTITY_MIGRATOR_CONN="postgresql://identity_service_migrator:PASSWORD@localhost:5432/core_banking" \
#   KEYCLOAK_ADMIN_PASSWORD="sA3gCgXQ0xenyv0tdK0XXbiCRjrkHWWaDKcqlEiAp8" \
#   bash deploy/local/seed-user-provisioning-staff.sh
# =============================================================================
set -euo pipefail

# ---------------------------------------------------------------------------
# Config — override via env
# ---------------------------------------------------------------------------
KC_BASE="${KEYCLOAK_BASE_URL:-http://localhost:8180}"
KC_REALM="${KEYCLOAK_REALM:-core-banking}"
KC_ADMIN_USER="${KEYCLOAK_ADMIN_USERNAME:-admin}"
KC_ADMIN_PASS="${KEYCLOAK_ADMIN_PASSWORD:?Set KEYCLOAK_ADMIN_PASSWORD}"

# PostgreSQL connection string for identity_service_migrator
# Format: postgresql://user:pass@host:port/dbname
DB_CONN="${IDENTITY_MIGRATOR_CONN:?Set IDENTITY_MIGRATOR_CONN=postgresql://identity_service_migrator:PASS@localhost:5432/core_banking}"

# Keycloak issuer (used as 'issuer' in user_identity table)
KC_ISSUER="${KEYCLOAK_ISSUER_URI:-http://localhost:8180/realms/core-banking}"

# Temporary password for all staff users (must be changed on first login)
TEMP_PASSWORD="${STAFF_TEMP_PASSWORD:-Change-Me-123!}"

# Fixed local branch ID (HEAD OFFICE) — tạo mới nếu branch service chưa seed
BRANCH_ID="${LOCAL_BRANCH_ID:-f1000000-0000-4000-8000-000000000001}"

# ---------------------------------------------------------------------------
# Colors
# ---------------------------------------------------------------------------
GREEN='\033[0;32m'; YELLOW='\033[1;33m'; RED='\033[0;31m'; NC='\033[0m'
info()  { echo -e "${GREEN}[INFO]${NC}  $*"; }
warn()  { echo -e "${YELLOW}[WARN]${NC}  $*"; }
error() { echo -e "${RED}[ERROR]${NC} $*" >&2; }

# ---------------------------------------------------------------------------
# Helpers
# ---------------------------------------------------------------------------
kc_admin_token() {
  curl -sf \
    -X POST "${KC_BASE}/realms/master/protocol/openid-connect/token" \
    -H "Content-Type: application/x-www-form-urlencoded" \
    -d "grant_type=password" \
    -d "client_id=admin-cli" \
    -d "username=${KC_ADMIN_USER}" \
    -d "password=${KC_ADMIN_PASS}" \
    | jq -r '.access_token'
}

kc() {
  # kc <method> <path> [body]
  local method="$1" path="$2" body="${3:-}"
  if [[ -n "$body" ]]; then
    curl -sf -X "$method" \
      "${KC_BASE}/admin/realms/${KC_REALM}${path}" \
      -H "Authorization: Bearer ${TOKEN}" \
      -H "Content-Type: application/json" \
      -d "$body"
  else
    curl -sf -X "$method" \
      "${KC_BASE}/admin/realms/${KC_REALM}${path}" \
      -H "Authorization: Bearer ${TOKEN}"
  fi
}

# Returns Keycloak user ID for exact username, or empty string if not found
kc_find_user() {
  local username="$1"
  kc GET "/users?username=${username}&exact=true" | jq -r '.[0].id // ""'
}

# Create or return existing Keycloak user; returns userId
kc_ensure_user() {
  local username="$1" first="$2" last="$3" email="$4"
  local existing
  existing=$(kc_find_user "$username")
  if [[ -n "$existing" ]]; then
    info "Keycloak user '${username}' already exists: ${existing}"
    echo "$existing"
    return
  fi

  local body
  body=$(jq -n \
    --arg u  "$username" \
    --arg f  "$first" \
    --arg l  "$last" \
    --arg e  "$email" \
    --arg p  "$TEMP_PASSWORD" \
    '{
      username: $u, firstName: $f, lastName: $l, email: $e,
      enabled: true, emailVerified: true,
      requiredActions: ["UPDATE_PASSWORD"],
      credentials: [{type:"password", value:$p, temporary:true}]
    }')

  # POST returns 201 with Location header; extract the ID from it
  local loc
  loc=$(curl -sf -o /dev/null -D - -X POST \
    "${KC_BASE}/admin/realms/${KC_REALM}/users" \
    -H "Authorization: Bearer ${TOKEN}" \
    -H "Content-Type: application/json" \
    -d "$body" \
    | grep -i '^location:' | tr -d '\r' | awk '{print $2}')

  local id="${loc##*/}"
  info "Created Keycloak user '${username}': ${id}"
  echo "$id"
}

# Assign a client role to a user by role name in identity-provisioner-cli
kc_assign_provisioner_role() {
  local user_id="$1" role_name="$2"

  # Get the client internal id
  local client_id
  client_id=$(kc GET "/clients?clientId=identity-provisioner-cli" | jq -r '.[0].id // ""')
  if [[ -z "$client_id" ]]; then
    warn "Client 'identity-provisioner-cli' not found in realm, skipping role assignment"
    return
  fi

  # Get role representation
  local role_rep
  role_rep=$(kc GET "/clients/${client_id}/roles/${role_name}" 2>/dev/null || echo "")
  if [[ -z "$role_rep" ]] || echo "$role_rep" | jq -e 'has("error")' &>/dev/null; then
    warn "Role '${role_name}' not found in client, skipping"
    return
  fi

  # Check if already assigned
  local already
  already=$(kc GET "/users/${user_id}/role-mappings/clients/${client_id}" \
    | jq -r --arg r "$role_name" '.[] | select(.name == $r) | .name')
  if [[ -n "$already" ]]; then
    info "Role '${role_name}' already assigned to user ${user_id}"
    return
  fi

  kc POST "/users/${user_id}/role-mappings/clients/${client_id}" "[${role_rep}]" > /dev/null
  info "Assigned Keycloak role '${role_name}' → user ${user_id}"
}

# Insert user_identity row (idempotent via ON CONFLICT DO NOTHING)
db_ensure_identity() {
  local user_id="$1" kc_user_id="$2"
  psql "$DB_CONN" -v ON_ERROR_STOP=1 -c "
    INSERT INTO identity_schema.user_identity
        (user_id, issuer, subject, party_id, status)
    VALUES ('${user_id}', '${KC_ISSUER}', '${kc_user_id}', NULL, 'ACTIVE')
    ON CONFLICT (issuer, subject) DO NOTHING;
  " > /dev/null
  info "DB identity mapping: user_id=${user_id} ↔ kc_id=${kc_user_id}"
}

# Insert authorization_grant BRANCH (idempotent)
db_ensure_grant() {
  local user_id="$1" permission="$2" branch_id="$3"
  psql "$DB_CONN" -v ON_ERROR_STOP=1 -c "
    INSERT INTO identity_schema.authorization_grant
        (user_id, permission, scope_type, scope_id)
    VALUES ('${user_id}', '${permission}', 'BRANCH', '${branch_id}')
    ON CONFLICT (user_id, permission, scope_type, scope_id) DO NOTHING;
  " > /dev/null
  info "DB grant: user_id=${user_id} → ${permission} BRANCH ${branch_id}"
}

# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------
info "============================================================"
info " User Provisioning Staff Seed — Local"
info " Keycloak : ${KC_BASE}/realms/${KC_REALM}"
info " Branch   : ${BRANCH_ID}"
info " Issuer   : ${KC_ISSUER}"
info "============================================================"

# Check dependencies
for cmd in curl jq psql; do
  if ! command -v "$cmd" &>/dev/null; then
    error "Required command not found: ${cmd}"; exit 1
  fi
done

# Ping Keycloak
if ! curl -sf --connect-timeout 3 "${KC_BASE}/realms/${KC_REALM}" > /dev/null; then
  error "Keycloak not reachable at ${KC_BASE}/realms/${KC_REALM}"
  exit 1
fi

# Ping DB
if ! psql "$DB_CONN" -c "SELECT 1" > /dev/null 2>&1; then
  error "Cannot connect to DB: ${DB_CONN}"
  exit 1
fi

# Get admin token
info "Obtaining Keycloak admin token..."
TOKEN=$(kc_admin_token)
if [[ -z "$TOKEN" ]]; then
  error "Failed to obtain admin token. Check KEYCLOAK_ADMIN_PASSWORD."
  exit 1
fi
info "Admin token obtained."

echo ""
info "--- Step 1: Tạo user 'teller-01' (BANK_TELLER / Giao dịch viên) ---"
TELLER_KC_ID=$(kc_ensure_user \
  "teller-01" "Teller" "01" "teller-01@local.test")

TELLER_IDENTITY_ID="e1000000-0000-4000-8000-000000000001"
db_ensure_identity "$TELLER_IDENTITY_ID" "$TELLER_KC_ID"
db_ensure_grant    "$TELLER_IDENTITY_ID" "user-provisioning:request" "$BRANCH_ID"
db_ensure_grant    "$TELLER_IDENTITY_ID" "user-provisioning:read"    "$BRANCH_ID"

echo ""
info "--- Step 2: Tạo user 'manager-01' (BRANCH_MANAGER / Trưởng phòng) ---"
MANAGER_KC_ID=$(kc_ensure_user \
  "manager-01" "Manager" "01" "manager-01@local.test")

MANAGER_IDENTITY_ID="e2000000-0000-4000-8000-000000000002"
db_ensure_identity "$MANAGER_IDENTITY_ID" "$MANAGER_KC_ID"
db_ensure_grant    "$MANAGER_IDENTITY_ID" "user-provisioning:approve" "$BRANCH_ID"
db_ensure_grant    "$MANAGER_IDENTITY_ID" "user-provisioning:read"    "$BRANCH_ID"

echo ""
info "--- Step 3: Tạo user 'iam-operator' (IAM Operator / Back-office) ---"
OPERATOR_KC_ID=$(kc_ensure_user \
  "iam-operator" "IAM" "Operator" "iam-operator@local.test")

OPERATOR_IDENTITY_ID="e3000000-0000-4000-8000-000000000003"
db_ensure_identity "$OPERATOR_IDENTITY_ID" "$OPERATOR_KC_ID"
# IAM operator dùng Keycloak client role, không cần authorization_grant BRANCH
# Nhưng cần active Identity mapping để requireOperatorRole() pass
kc_assign_provisioner_role "$OPERATOR_KC_ID" "operator"

echo ""
info "--- Step 4: Tạo user 'iam-approver' (IAM Approver / dùng cho approve role assignment cũ) ---"
APPROVER_KC_ID=$(kc_ensure_user \
  "iam-approver" "IAM" "Approver" "iam-approver@local.test")

APPROVER_IDENTITY_ID="e4000000-0000-4000-8000-000000000004"
db_ensure_identity "$APPROVER_IDENTITY_ID" "$APPROVER_KC_ID"
kc_assign_provisioner_role "$APPROVER_KC_ID" "approver"

echo ""
info "============================================================"
info " SEED HOÀN THÀNH"
info "============================================================"
echo ""
echo "Users đã được tạo trong Keycloak realm '${KC_REALM}':"
echo ""
printf "  %-20s %-15s %-45s %s\n" "Username" "Role" "Email" "Mật khẩu tạm"
printf "  %-20s %-15s %-45s %s\n" "--------" "----" "-----" "-------------"
printf "  %-20s %-15s %-45s %s\n" "teller-01"   "BANK_TELLER"    "teller-01@local.test"   "${TEMP_PASSWORD}"
printf "  %-20s %-15s %-45s %s\n" "manager-01"  "BRANCH_MANAGER" "manager-01@local.test"  "${TEMP_PASSWORD}"
printf "  %-20s %-15s %-45s %s\n" "iam-operator" "operator(CLI)" "iam-operator@local.test" "${TEMP_PASSWORD}"
printf "  %-20s %-15s %-45s %s\n" "iam-approver" "approver(CLI)" "iam-approver@local.test" "${TEMP_PASSWORD}"
echo ""
echo "Branch ID mặc định: ${BRANCH_ID}"
echo "  teller-01  → user-provisioning:request  BRANCH ${BRANCH_ID}"
echo "  teller-01  → user-provisioning:read     BRANCH ${BRANCH_ID}"
echo "  manager-01 → user-provisioning:approve  BRANCH ${BRANCH_ID}"
echo "  manager-01 → user-provisioning:read     BRANCH ${BRANCH_ID}"
echo ""
echo "Lưu ý:"
echo "  - Tất cả users bắt đầu ở trạng thái enabled=true, requiredActions=[UPDATE_PASSWORD]"
echo "  - Lần đăng nhập đầu tiên sẽ yêu cầu đổi mật khẩu"
echo "  - iam-operator/iam-approver dùng qua CLI (Device Authorization Flow)"
echo "  - Để override branch ID: LOCAL_BRANCH_ID=<uuid> bash seed-user-provisioning-staff.sh"
echo ""

