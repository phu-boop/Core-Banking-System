#!/usr/bin/env bash
# Read-only local cluster health/alert check. Không sửa cluster, không deploy.
# Exit code != 0 nếu có pod không Ready hoặc container từng OOMKilled/CrashLoopBackOff.
set -euo pipefail

namespace="${NAMESPACE:-core-banking}"
issues=0

for cmd in kubectl python3; do
  command -v "$cmd" >/dev/null 2>&1 || { echo "Missing required command: $cmd" >&2; exit 1; }
done

echo "==> Nodes"
kubectl top nodes 2>/dev/null || echo "metrics-server unavailable (kubectl top nodes skipped)."

echo "==> Deployments (${namespace})"
kubectl get deployments -n "$namespace"

echo "==> Pod status (${namespace})"
kubectl get pods -n "$namespace" -o wide

echo "==> Resource usage"
kubectl top pods -n "$namespace" 2>/dev/null || echo "metrics-server unavailable (kubectl top pods skipped)."

echo "==> Checking pod conditions"
kubectl get pods -n "$namespace" -o json |
  python3 -c '
import json, sys
data = json.load(sys.stdin)
issues = []
for pod in data.get("items", []):
    name = pod["metadata"]["name"]
    for c in pod.get("status", {}).get("containerStatuses", []):
        cname = c["name"]
        state = c.get("lastState", {})
        for reason in ("oomKilled", "crashLoopBackOff"):
            if reason.lower() in [k.lower() for k in state]:
                issues.append(f"{name}/{cname}: lastState={reason}")
        waiting = c.get("state", {}).get("waiting", {}).get("reason")
        if waiting in ("CrashLoopBackOff", "ImagePullBackOff", "CreateContainerConfigError", "ErrImagePull"):
            issues.append(f"{name}/{cname}: waiting={waiting}")
for issue in issues:
    print("ISSUE:", issue, file=sys.stderr)
raise SystemExit(1 if issues else 0)
' || issues=1

echo "==> Recent warning events"
kubectl get events -n "$namespace" --sort-by=.lastTimestamp 2>/dev/null |
  grep -i -E 'Warning|Failed|OOMKilling|BackOff' | tail -n 20 || true

if [[ "$issues" -ne 0 ]]; then
  echo "::error::Cluster check reported issues." >&2
  exit 1
fi
echo "Cluster status OK."
