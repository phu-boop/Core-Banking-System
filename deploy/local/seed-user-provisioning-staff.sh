#!/usr/bin/env bash
# =============================================================================
# seed-user-provisioning-staff.sh
#
# Seed users local để test chức năng User Provisioning trên UI.
#
# Tạo:
#   1. Chi nhánh "HO" (Head Office) qua branch-service API (nếu chưa có)
#   2. Keycloak users: teller-01, manager-01, iam-operator, iam-approver
#   3. Identity mappings (user_identity) cho cả 4 users
#   4. Authorization grants BRANCH cho teller-01, manager-01
#      (dùng direct authorization_grant — đây là local seed, không qua provisioner workflow)
#
# Actors sau seed:
#   teller-01    → user-provisioning:request + user-provisioning:read (BRANCH HO)
#                  Đăng nhập vào trang Teller Portal hoặc gọi API tạo request
#   manager-01   → user-provisioning:approve + user-provisioning:read (BRANCH HO)
#                  Phê duyệt / từ chối request của teller
#   iam-operator → Keycloak role "operator" trên identity-provisioner-cli
#                  Gọi apply/activate qua CLI (Device Auth Flow)
#   iam-approver → Keycloak role "approver" trên identity-provisioner-cli
#                  Approve role assignment qua CLI
#
# Yêu cầu:
#   - Keycloak đang chạy: http://localhost:8180
#   - Branch service đang chạy: http://localhost:8082
#   - PostgreSQL identity DB đang chạy, kết nối được bằng identity_service_migrator
#   - curl, jq đã cài
#   - Identity migrations V1–V16 đã chạy
#
# Cách dùng:
#   KEYCLOAK_ADMIN_PASSWORD="<password>" \
#   IDENTITY_MIGRATOR_CONN="postgresql://identity_service_migrator:<pass>@localhost:5432/core_banking" \
#   BRANCH_ADMIN_TOKEN="<JWT token của admin có quyền tạo branch>" \
#   bash deploy/local/seed-user-provisioning-staff.sh
#
# Hoặc dùng file .env:
#   source deploy/local/.env
#   IDENTITY_MIGRATOR_CONN="postgresql://identity_service_migrator:${IDENTITY_SERVICE_MIGRATOR_PASSWORD}@localhost:5432/core_banking" \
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

BRANCH_API="${BRANCH_SERVICE_URL:-http://localhost:8082}"

# JWT token dùng để tạo branch (cần quyền branch:admin)
# Nếu không set, script sẽ skip bước tạo branch và dùng BRANCH_ID có sẵn
BRANCH_ADMIN_TOKEN="${BRANCH_ADMIN_TOKEN:-}"

# Branch ID cố định nếu branch đã tồn tại hoặc không tạo được qua API
# Script sẽ ghi override file này nếu tạo branch thành công
BRANCH_ID_FILE="/tmp/core-banking-local-branch-id.txt"
BRANCH_ID="${LOCAL_BRANCH_ID:-}"

# PostgreSQL connection cho identity_service_migrator
DB_CONN="${IDENTITY_MIGRATOR_CONN:?Set IDENTITY_MIGRATOR_CONN=postgresql://identity_service_migrator:PASS@localhost:5432/core_banking}"

# Issuer trong user_identity (phải khớp với KEYCLOAK_ISSUER_URI của services)
KC_ISSUER="${KEYCLOAK_ISSUER_URI:-http://localhost:8180/realms/core-banking}"

# Mật khẩu tạm cho tất cả staff users (bắt buộc đổi lần đầu đăng nhập)
TEMP_PASSWORD="${STAFF_TEMP_PASSWORD:-Staff@Local123!}"

# Fixed identity UUIDs (pre-assigned để idempotent)
TELLER_IDENTITY_ID="e1000000-0000-4000-8000-000000000001"
MANAGER_IDENTITY_ID="e2000000-0000-4000-8000-000000000002"
OPERATOR_IDENTITY_ID="e3000000-0000-4000-8000-000000000003"
APPROVER_IDENTITY_ID="e4000000-0000-4000-8000-000000000004"

# BANK_TELLER v5 và BRANCH_MANAGER v5 từ migration V25 (thêm cash:* & receipt:*)
TELLER_ROLE_VERSION_ID="20000000-0000-4000-8000-000000000009"
MANAGER_ROLE_VERSION_ID="20000000-0000-4000-8000-000000000010"

# ---------------------------------------------------------------------------
# Colors
# ---------------------------------------------------------------------------
GREEN='\033[0;32m'; YELLOW='\033[1;33m'; RED='\033[0;31m'; CYAN='\033[0;36m'; NC='\033[0m'
info()    { echo -e "${GREEN}[INFO]${NC}  $*"; }
step()    { echo -e "${CYAN}[STEP]${NC}  $*"; }
warn()    { echo -e "${YELLOW}[WARN]${NC}  $*"; }
err()     { echo -e "${RED}[ERROR]${NC} $*" >&2; }

# ---------------------------------------------------------------------------
# Dependency checks
# ---------------------------------------------------------------------------
for cmd in curl jq psql; do
  if ! command -v "$cmd" &>/dev/null; then
    err "Required command not found: ${cmd}"; exit 1
  fi
done

# ---------------------------------------------------------------------------
# Keycloak helpers
# ---------------------------------------------------------------------------
KC_TOKEN=""

kc_admin_token() {
  local tok
  tok=$(curl -sf \
    -X POST "${KC_BASE}/realms/master/protocol/openid-connect/token" \
    -H "Content-Type: application/x-www-form-urlencoded" \
    -d "grant_type=password&client_id=admin-cli" \
    --data-urlencode "username=${KC_ADMIN_USER}" \
    --data-urlencode "password=${KC_ADMIN_PASS}" \
    | jq -r '.access_token // empty')
  if [[ -z "$tok" ]]; then
    err "Failed to get Keycloak admin token — check KEYCLOAK_ADMIN_PASSWORD and Keycloak status"
    exit 1
  fi
  echo "$tok"
}

kc_get() {
  curl -sf -X GET \
    "${KC_BASE}/admin/realms/${KC_REALM}${1}" \
    -H "Authorization: Bearer ${KC_TOKEN}"
}

kc_post() {
  local path="$1" body="${2:-}"
  if [[ -n "$body" ]]; then
    curl -sf -X POST \
      "${KC_BASE}/admin/realms/${KC_REALM}${path}" \
      -H "Authorization: Bearer ${KC_TOKEN}" \
      -H "Content-Type: application/json" \
      -d "$body"
  else
    curl -sf -X POST \
      "${KC_BASE}/admin/realms/${KC_REALM}${path}" \
      -H "Authorization: Bearer ${KC_TOKEN}"
  fi
}

# Returns Keycloak user UUID or "" if not found
kc_find_user() {
  kc_get "/users?username=${1}&exact=true" | jq -r '.[0].id // ""'
}

# Create Keycloak user (enabled, UPDATE_PASSWORD required), return uuid
kc_create_user() {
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
    --arg u "$username" --arg f "$first" --arg l "$last" \
    --arg e "$email"   --arg p "$TEMP_PASSWORD" \
    '{
       username: $u, firstName: $f, lastName: $l, email: $e,
       enabled: true, emailVerified: true,
       requiredActions: ["UPDATE_PASSWORD"],
       credentials: [{type:"password", value:$p, temporary:true}]
     }')

  local location
  location=$(curl -sf -o /dev/null -D - \
    -X POST "${KC_BASE}/admin/realms/${KC_REALM}/users" \
    -H "Authorization: Bearer ${KC_TOKEN}" \
    -H "Content-Type: application/json" \
    -d "$body" \
    | grep -i '^location:' | tr -d '\r' | awk '{print $2}')

  if [[ -z "$location" ]]; then
    err "Failed to create Keycloak user '${username}'"
    exit 1
  fi

  local id="${location##*/}"
  info "Created Keycloak user '${username}': ${id}"
  echo "$id"
}

# Assign a client role in identity-provisioner-cli to a user
kc_assign_provisioner_role() {
  local user_id="$1" role_name="$2"

  local client_internal_id
  client_internal_id=$(kc_get "/clients?clientId=identity-provisioner-cli" \
    | jq -r '.[0].id // ""')
  if [[ -z "$client_internal_id" ]]; then
    warn "Client 'identity-provisioner-cli' not found — skipping role '${role_name}'"
    return
  fi

  # Get role representation
  local role_json
  role_json=$(curl -sf \
    "${KC_BASE}/admin/realms/${KC_REALM}/clients/${client_internal_id}/roles/${role_name}" \
    -H "Authorization: Bearer ${KC_TOKEN}" 2>/dev/null || echo "")
  if [[ -z "$role_json" ]] || echo "$role_json" | jq -e 'has("error")' &>/dev/null; then
    warn "Role '${role_name}' not found in identity-provisioner-cli — skipping"
    return
  fi

  # Check already assigned
  local already
  already=$(kc_get "/users/${user_id}/role-mappings/clients/${client_internal_id}" \
    | jq -r --arg r "$role_name" '.[] | select(.name == $r) | .name')
  if [[ -n "$already" ]]; then
    info "Role '${role_name}' already assigned to ${user_id}"
    return
  fi

  kc_post "/users/${user_id}/role-mappings/clients/${client_internal_id}" "[${role_json}]" \
    > /dev/null
  info "Assigned Keycloak role '${role_name}' → ${user_id}"
}

# ---------------------------------------------------------------------------
# DB helpers
# ---------------------------------------------------------------------------
db_exec() {
  psql "$DB_CONN" -v ON_ERROR_STOP=1 -c "$1" -q
}

db_ensure_identity() {
  local user_id="$1" kc_uuid="$2"
  db_exec "
    INSERT INTO identity_schema.user_identity
        (user_id, issuer, subject, party_id, status)
    VALUES ('${user_id}', '${KC_ISSUER}', '${kc_uuid}', NULL, 'ACTIVE')
    ON CONFLICT (issuer, subject) DO NOTHING;
  "
  info "DB identity: user_id=${user_id} ↔ kc=${kc_uuid}"
}

# Direct authorization_grant (immediate, no provisioner workflow needed for local seed)
db_ensure_grant() {
  local user_id="$1" permission="$2" branch_id="$3"
  db_exec "
    INSERT INTO identity_schema.authorization_grant
        (user_id, permission, scope_type, scope_id)
    VALUES ('${user_id}', '${permission}', 'BRANCH', '${branch_id}')
    ON CONFLICT (user_id, permission, scope_type, scope_id) DO NOTHING;
  "
  info "DB grant: ${permission} BRANCH ${branch_id} → user ${user_id}"
}

# Role assignment (cách production — P0-1 hasGrant() resolve qua role_assignment)
db_ensure_role_assignment() {
  local assignment_id="$1" user_id="$2" role_version_id="$3" scope_type="$4" scope_id="$5"
  db_exec "
    INSERT INTO identity_schema.role_assignment
        (assignment_id, user_id, role_version_id, scope_type, scope_id,
         status, assigned_by, valid_from)
    VALUES (
        '${assignment_id}',
        '${user_id}',
        '${role_version_id}',
        '${scope_type}',
        '${scope_id}',
        'ACTIVE',
        'SYSTEM:LOCAL_SEED',
        CURRENT_TIMESTAMP
    )
    ON CONFLICT (assignment_id) DO NOTHING;
  "
  info "DB role_assignment: ${role_version_id} ${scope_type}=${scope_id} → user ${user_id}"
}

# ---------------------------------------------------------------------------
# Branch helpers
# ---------------------------------------------------------------------------
ensure_branch() {
  # If LOCAL_BRANCH_ID was set explicitly, prefer it over any stale stored file
  if [[ -n "$BRANCH_ID" ]]; then
    info "Using explicit LOCAL_BRANCH_ID: ${BRANCH_ID}"
    return
  fi

  # Otherwise try to load from file
  if [[ -f "$BRANCH_ID_FILE" ]]; then
    local stored_id
    stored_id=$(cat "$BRANCH_ID_FILE")
    if [[ -n "$stored_id" ]]; then
      BRANCH_ID="$stored_id"
      info "Branch ID loaded from ${BRANCH_ID_FILE}: ${BRANCH_ID}"
      return
    fi
  fi

  # Try to create branch via API
  if [[ -z "$BRANCH_ADMIN_TOKEN" ]]; then
    warn "BRANCH_ADMIN_TOKEN not set — cannot create branch via API."
    warn "Options:"
    warn "  1. Set LOCAL_BRANCH_ID=<uuid> to use an existing branch"
    warn "  2. Set BRANCH_ADMIN_TOKEN=<JWT> to create branch via API"
    warn "  3. Create a branch via UI first, then re-run with LOCAL_BRANCH_ID"
    err "Cannot proceed without a branch ID. Exiting."
    exit 1
  fi

  info "Creating branch 'HO' (Head Office) via branch-service API..."

  local response
  response=$(curl -sf -X POST \
    "${BRANCH_API}/v1/branches" \
    -H "Authorization: Bearer ${BRANCH_ADMIN_TOKEN}" \
    -H "Content-Type: application/json" \
    -H "Idempotency-Key: local-seed-branch-ho-v1" \
    -d '{"code":"HO","name":"Head Office"}' 2>&1)

  if [[ $? -ne 0 ]]; then
    err "Failed to create branch via ${BRANCH_API}/v1/branches"
    err "Response: ${response}"
    err "Set LOCAL_BRANCH_ID=<uuid> if the branch already exists"
    exit 1
  fi

  BRANCH_ID=$(echo "$response" | jq -r '.branchId // empty')
  if [[ -z "$BRANCH_ID" ]]; then
    err "Branch API returned no branchId. Response: ${response}"
    exit 1
  fi

  echo "$BRANCH_ID" > "$BRANCH_ID_FILE"
  info "Branch 'HO' created: ${BRANCH_ID} (saved to ${BRANCH_ID_FILE})"
}

# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------
echo ""
echo -e "${CYAN}============================================================${NC}"
echo -e "${CYAN} User Provisioning Staff Seed — Local${NC}"
echo -e "${CYAN}============================================================${NC}"
echo ""

# Health checks
info "Checking Keycloak at ${KC_BASE}/realms/${KC_REALM}..."
if ! curl -sf --connect-timeout 5 "${KC_BASE}/realms/${KC_REALM}" > /dev/null; then
  err "Keycloak not reachable at ${KC_BASE}"; exit 1
fi

info "Checking DB connection..."
if ! psql "$DB_CONN" -c "SELECT 1" -q > /dev/null 2>&1; then
  err "Cannot connect to DB: ${DB_CONN}"; exit 1
fi

# Admin token
step "Lấy Keycloak admin token..."
KC_TOKEN=$(kc_admin_token)
info "Admin token OK"

# Branch
echo ""
step "1 — Đảm bảo chi nhánh HO tồn tại..."
ensure_branch
echo "    Branch ID: ${BRANCH_ID}"

# ---------------------------------------------------------------------------
# Teller-01
# ---------------------------------------------------------------------------
echo ""
step "2 — Tạo user 'teller-01' (Giao dịch viên / BANK_TELLER)..."
TELLER_KC_ID=$(kc_create_user "teller-01" "Teller" "01" "teller-01@local.test")

db_ensure_identity "$TELLER_IDENTITY_ID" "$TELLER_KC_ID"

# Role assignment BANK_TELLER v2 → scope BRANCH
# BANK_TELLER v2 (20000000-0000-4000-8000-000000000003) chứa user-provisioning:request/read + account-opening:request/read + branch:read
db_ensure_role_assignment \
  "a1000000-0000-4000-8000-000000000001" \
  "$TELLER_IDENTITY_ID" \
  "$TELLER_ROLE_VERSION_ID" \
  "BRANCH" \
  "$BRANCH_ID"

# Thêm direct grant để hasGrant() luôn resolve đúng bất kể cache
db_ensure_grant "$TELLER_IDENTITY_ID" "user-provisioning:request" "$BRANCH_ID"
db_ensure_grant "$TELLER_IDENTITY_ID" "user-provisioning:read"    "$BRANCH_ID"
db_ensure_grant "$TELLER_IDENTITY_ID" "account-opening:request"   "$BRANCH_ID"
db_ensure_grant "$TELLER_IDENTITY_ID" "account-opening:read"      "$BRANCH_ID"
db_ensure_grant "$TELLER_IDENTITY_ID" "party:lookup"              "$BRANCH_ID"
db_ensure_grant "$TELLER_IDENTITY_ID" "account-lifecycle:request" "$BRANCH_ID"
db_ensure_grant "$TELLER_IDENTITY_ID" "account-lifecycle:read"    "$BRANCH_ID"

# ---------------------------------------------------------------------------
# Manager-01
# ---------------------------------------------------------------------------
echo ""
step "3 — Tạo user 'manager-01' (Trưởng phòng / BRANCH_MANAGER)..."
MANAGER_KC_ID=$(kc_create_user "manager-01" "Manager" "01" "manager-01@local.test")

db_ensure_identity "$MANAGER_IDENTITY_ID" "$MANAGER_KC_ID"

# Role assignment BRANCH_MANAGER v2 → scope BRANCH
# BRANCH_MANAGER v2 (20000000-0000-4000-8000-000000000004) chứa user-provisioning:approve/read + account-opening:approve/read + branch:read
db_ensure_role_assignment \
  "a2000000-0000-4000-8000-000000000002" \
  "$MANAGER_IDENTITY_ID" \
  "$MANAGER_ROLE_VERSION_ID" \
  "BRANCH" \
  "$BRANCH_ID"

db_ensure_grant "$MANAGER_IDENTITY_ID" "user-provisioning:approve" "$BRANCH_ID"
db_ensure_grant "$MANAGER_IDENTITY_ID" "user-provisioning:read"    "$BRANCH_ID"
db_ensure_grant "$MANAGER_IDENTITY_ID" "account-opening:approve"   "$BRANCH_ID"
db_ensure_grant "$MANAGER_IDENTITY_ID" "account-opening:read"      "$BRANCH_ID"
db_ensure_grant "$MANAGER_IDENTITY_ID" "party:lookup"              "$BRANCH_ID"
db_ensure_grant "$MANAGER_IDENTITY_ID" "account-lifecycle:approve" "$BRANCH_ID"
db_ensure_grant "$MANAGER_IDENTITY_ID" "account-lifecycle:read"    "$BRANCH_ID"

# ---------------------------------------------------------------------------
# IAM Operator
# ---------------------------------------------------------------------------
echo ""
step "4 — Tạo user 'iam-operator' (IAM Operator / identity-provisioner-cli:operator)..."
OPERATOR_KC_ID=$(kc_create_user "iam-operator" "IAM" "Operator" "iam-operator@local.test")

db_ensure_identity "$OPERATOR_IDENTITY_ID" "$OPERATOR_KC_ID"
kc_assign_provisioner_role "$OPERATOR_KC_ID" "operator"

# ---------------------------------------------------------------------------
# IAM Approver
# ---------------------------------------------------------------------------
echo ""
step "5 — Tạo user 'iam-approver' (IAM Approver / identity-provisioner-cli:approver)..."
APPROVER_KC_ID=$(kc_create_user "iam-approver" "IAM" "Approver" "iam-approver@local.test")

db_ensure_identity "$APPROVER_IDENTITY_ID" "$APPROVER_KC_ID"
kc_assign_provisioner_role "$APPROVER_KC_ID" "approver"

# ---------------------------------------------------------------------------
# Summary
# ---------------------------------------------------------------------------
echo ""
echo -e "${CYAN}============================================================${NC}"
echo -e "${CYAN} SEED HOÀN THÀNH${NC}"
echo -e "${CYAN}============================================================${NC}"
echo ""
echo -e "  ${GREEN}Chi nhánh${NC}"
echo    "    Branch ID  : ${BRANCH_ID}"
echo    "    Tên        : Head Office (HO)"
echo ""
echo -e "  ${GREEN}Users (mật khẩu tạm: ${TEMP_PASSWORD})${NC}"
echo ""
printf  "  %-16s %-30s %s\n" "Username" "Email" "Vai trò"
printf  "  %-16s %-30s %s\n" "--------" "-----" "-------"
printf  "  %-16s %-30s %s\n" "teller-01"   "teller-01@local.test"   "BANK_TELLER v5    → user-provisioning + account-opening + account-lifecycle + cash/receipt + party:lookup BRANCH ${BRANCH_ID}"
printf  "  %-16s %-30s %s\n" "manager-01"  "manager-01@local.test"  "BRANCH_MANAGER v5 → user-provisioning + account-opening + account-lifecycle + cash/receipt + party:lookup BRANCH ${BRANCH_ID}"
printf  "  %-16s %-30s %s\n" "iam-operator" "iam-operator@local.test" "CLI role: operator (apply/activate)"
printf  "  %-16s %-30s %s\n" "iam-approver" "iam-approver@local.test" "CLI role: approver (approve role assignment)"
echo ""
echo "  Lưu ý:"
echo "    - Lần đầu đăng nhập bắt buộc đổi mật khẩu (UPDATE_PASSWORD)"
echo "    - teller-01 đăng nhập Teller Portal (:3002) qua core-banking-teller client"
echo "    - manager-01 đăng nhập Admin Portal (:3001) qua core-banking-admin client"
echo "    - iam-operator / iam-approver dùng CLI (Device Authorization Flow)"
echo "    - Branch ID đã được lưu vào: ${BRANCH_ID_FILE}"
echo ""
echo "  Để test POST /internal/v1/user-provisioning/requests:"
echo "    branchId = \"${BRANCH_ID}\""
echo ""
