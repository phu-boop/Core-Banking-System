#!/usr/bin/env bash
# Manual backup của Postgres theo từng database (core_banking, keycloak).
# CHỈ dump; KHÔNG restore tự động, KHÔNG xoá volume, KHÔNG đụng Kubernetes.
# Lưu ngoài repo theo mặc định: ~/.core-banking-backups/<timestamp>/
# Usage: bash deploy/local/backup-postgres.sh
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
local_dir="$repo_root/deploy/local"
env_file="$local_dir/.env"
compose_file="$local_dir/docker-compose.yml"
backup_root="${BACKUP_ROOT:-${HOME}/.core-banking-backups}"

[[ -f "$env_file" ]] || { echo "Missing $env_file (run setup-minikube-local.sh first)." >&2; exit 1; }
for cmd in docker python3; do
  command -v "$cmd" >/dev/null 2>&1 || { echo "Missing required command: $cmd" >&2; exit 1; }
done

set -a
source "$env_file"
set +a

stamp="$(date -u +%Y%m%dT%H%M%SZ)"
out_dir="${backup_root}/${stamp}"
mkdir -p "$out_dir"
chmod 700 "$out_dir"

pg_user="${POSTGRES_SUPERUSER:-postgres}"
for db in core_banking keycloak; do
  out_file="${out_dir}/${db}.dump"
  echo "==> Dumping ${db} -> ${out_file}"
  docker compose --env-file "$env_file" -f "$compose_file" exec -T postgres \
    pg_dump --username "$pg_user" --dbname "$db" --format=custom --no-owner --no-privileges \
    > "$out_file"
  python3 - "$out_file" <<'PY'
import sys
with open(sys.argv[1], "rb") as f:
    magic = f.read(5)
if magic != b"PGDMP":
    raise SystemExit(f"Invalid pg_dump custom format: {sys.argv[1]!r}")
PY
done

cat > "${out_dir}/manifest.json" <<EOF
{
  "created_at_utc": "${stamp}",
  "databases": ["core_banking", "keycloak"],
  "format": "pg_dump --format=custom --no-owner --no-privileges",
  "restore": "MANUAL ONLY - xem docs/devops/ci-cd/local-kubernetes/operations-runbook.md"
}
EOF
echo "Backup complete: ${out_dir}"
