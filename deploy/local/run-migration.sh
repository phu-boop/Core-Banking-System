#!/usr/bin/env bash
# Banking-safe Flyway migration Job (THỦ CÔNG, có approval + backup gate).
# Không tự chạy khi app start, không flyway undo, không destructive auto rollback.
# Usage:
#   bash deploy/local/backup-postgres.sh
#   MIGRATION_APPROVER="<ten nguoi duyet>" bash deploy/local/run-migration.sh <service> --confirmed
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
namespace="${NAMESPACE:-core-banking}"
backup_root="${BACKUP_ROOT:-${HOME}/.core-banking-backups}"
backup_max_age_hours="${BACKUP_MAX_AGE_HOURS:-24}"
history_file="${repo_root}/deploy/local/migrations-history.jsonl"
flyway_image="flyway/flyway:11@sha256:782c5c207ffb5ac6336139fda4f4295bd9991ef63ad36919406d4268740069bb"

services="identity party branch corporate account ledger transfer payment audit notification reporting"

service="${1:-}"
if [[ $# -ne 2 || "${2:-}" != "--confirmed" ]]; then
  echo "Usage: MIGRATION_APPROVER=<name> $0 <service> --confirmed" >&2
  echo "Services: ${services}" >&2
  exit 2
fi
if [[ " $services " != *" ${service} "* ]]; then
  echo "::error::Unsupported service: ${service}" >&2
  exit 2
fi
if [[ -z "${MIGRATION_APPROVER:-}" ]]; then
  echo "::error::MIGRATION_APPROVER is required (manual approval gate)." >&2
  exit 2
fi

for cmd in kubectl python3; do
  command -v "$cmd" >/dev/null 2>&1 || { echo "Missing required command: $cmd" >&2; exit 1; }
done

migration_dir="${repo_root}/services/${service}-service/src/main/resources/db/migration"
shopt -s nullglob
sql_files=("${migration_dir}"/*.sql)
if [[ ${#sql_files[@]} -eq 0 ]]; then
  echo "::error::No migration SQL found in ${migration_dir}" >&2
  exit 1
fi

# Gate 1: fresh backup
backup_dir=""
while IFS= read -r candidate; do
  [[ -n "$candidate" ]] || continue
  backup_dir="$(dirname "$candidate")"
  break
done < <(find "$backup_root" -mindepth 2 -maxdepth 2 -name core_banking.dump \
  -mmin "-$((backup_max_age_hours * 60))" -print 2>/dev/null | sort -r | head -n 1)
if [[ -z "$backup_dir" ]]; then
  echo "::error::No fresh backup (< ${backup_max_age_hours}h) found in ${backup_root}." >&2
  echo "Run: bash deploy/local/backup-postgres.sh" >&2
  exit 1
fi
echo "Using backup: ${backup_dir}"

# Gate 2: namespace and migrator secret
kubectl get namespace "$namespace" >/dev/null
secret_name="${service}-service-migrator-credentials"
kubectl get secret "$secret_name" -n "$namespace" >/dev/null || {
  echo "::error::Missing ${secret_name}; run deploy/local/setup-minikube-local.sh" >&2
  exit 1;
}

# Gate 3: ConfigMap chứa đúng SQL của commit hiện tại
cm_name="${service}-migrations"
kubectl create configmap "$cm_name" -n "$namespace" \
  --from-file="${migration_dir}" \
  --dry-run=client -o yaml | kubectl apply -f -

job_name="migrate-${service}-$(date -u +%Y%m%d%H%M%S)"

rendered="$(python3 - "$job_name" "$namespace" "$service" "$cm_name" "$flyway_image" <<'PY'
import json, sys
job, ns, service, cm, image = sys.argv[1:6]
env = [
    {"name": "FLYWAY_URL", "value": "jdbc:postgresql://postgres:5432/core_banking"},
    {"name": "FLYWAY_USER", "value": f"{service}_service_migrator"},
    {"name": "FLYWAY_PASSWORD", "valueFrom": {"secretKeyRef": {"name": f"{service}-service-migrator-credentials", "key": "password"}}},
    {"name": "FLYWAY_SCHEMAS", "value": f"{service}_schema"},
    {"name": "FLYWAY_DEFAULT_SCHEMA", "value": f"{service}_schema"},
    {"name": "FLYWAY_LOCATIONS", "value": "filesystem:/flyway/sql"},
    {"name": "FLYWAY_VALIDATE_ON_MIGRATE", "value": "true"},
    {"name": "FLYWAY_BASELINE_ON_MIGRATE", "value": "false"},
    {"name": "FLYWAY_LOCK_TIMEOUT", "value": "30000"},
]
manifest = {
    "apiVersion": "batch/v1",
    "kind": "Job",
    "metadata": {"name": job, "namespace": ns, "labels": {"app.kubernetes.io/name": job}},
    "spec": {
        "backoffLimit": 0,
        "activeDeadlineSeconds": 600,
        "ttlSecondsAfterFinished": 86400,
        "template": {
            "metadata": {"labels": {"app.kubernetes.io/name": job}},
            "spec": {
                "serviceAccountName": "core-banking-app",
                "automountServiceAccountToken": False,
                "restartPolicy": "Never",
                "containers": [{
                    "name": "flyway",
                    "image": image,
                    "args": ["migrate"],
                    "env": env,
                    "resources": {"requests": {"cpu": "100m", "memory": "128Mi"}, "limits": {"cpu": "500m", "memory": "512Mi"}},
                    "securityContext": {"allowPrivilegeEscalation": False, "capabilities": {"drop": ["ALL"]}},
                    "volumeMounts": [{"name": "sql", "mountPath": "/flyway/sql", "readOnly": True}],
                }],
                "volumes": [{"name": "sql", "configMap": {"name": cm}}],
            },
        },
    },
}
print(json.dumps(manifest, indent=2))
PY
)"

echo "==> Applying migration Job ${job_name} for ${service}_schema (approved by ${MIGRATION_APPROVER})"
printf '%s\n' "$rendered" | kubectl apply -f -
kubectl wait --for=condition=complete "job/${job_name}" -n "$namespace" --timeout=600s || {
  echo "::error::Migration Job ${job_name} FAILED or timed out. CD must STOP." >&2
  echo "Inspect: kubectl logs job/${job_name} -n ${namespace}" >&2
  echo "Do NOT run destructive undo/drop. Review backup at ${backup_dir}." >&2
  python3 - "$history_file" "$service" "$MIGRATION_APPROVER" "$job_name" "$backup_dir" "failed" <<'PY'
import datetime, json, sys
rec = dict(service=sys.argv[2], approver=sys.argv[3], job=sys.argv[4], backup=sys.argv[5],
           result=sys.argv[6], at=datetime.datetime.now(datetime.timezone.utc).isoformat())
with open(sys.argv[1], "a", encoding="utf-8") as f:
    f.write(json.dumps(rec, ensure_ascii=False) + "\n")
PY
  exit 1
}

kubectl logs "job/${job_name}" -n "$namespace" --tail=100
python3 - "$history_file" "$service" "$MIGRATION_APPROVER" "$job_name" "$backup_dir" "succeeded" <<'PY'
import datetime, json, sys
rec = dict(service=sys.argv[2], approver=sys.argv[3], job=sys.argv[4], backup=sys.argv[5],
           result=sys.argv[6], at=datetime.datetime.now(datetime.timezone.utc).isoformat())
with open(sys.argv[1], "a", encoding="utf-8") as f:
    f.write(json.dumps(rec, ensure_ascii=False) + "\n")
PY
echo "Migration Job ${job_name} succeeded. Proceed with CD deploy only."
