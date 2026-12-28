#!/usr/bin/env bash
# Read-only smoke test for the local Kubernetes deployment.
# Usage: bash deploy/local/k8s-smoke.sh [--require-immutable]
set -euo pipefail

namespace="${NAMESPACE:-core-banking}"
require_immutable=0
[[ "${1:-}" == "--require-immutable" ]] && require_immutable=1

for cmd in kubectl curl python3; do
  command -v "$cmd" >/dev/null 2>&1 || { echo "Missing required command: $cmd" >&2; exit 1; }
done

echo "==> Deployments in ${namespace}"
kubectl get deployments -n "$namespace"

if [[ "$require_immutable" -eq 1 ]]; then
  images="$(kubectl get deployments -n "$namespace" \
    -o jsonpath='{range .items[*]}{.metadata.name}={.spec.template.spec.containers[0].image}{"\n"}{end}')"
  while IFS='=' read -r name image; do
    [[ -n "${name:-}" ]] || continue
    # Chỉ kiểm tra image do mình publish (ghcr.io/... hoặc core-banking/...),
    # bỏ qua workload hạ tầng như cloudflared (pin theo version@sha256).
    if [[ "$image" != ghcr.io/* && "$image" != core-banking/* ]]; then
      continue
    fi
    if [[ "$image" == *":ci" || "$image" == *":latest" || "$image" != *"@sha256:"* ]]; then
      echo "::error::${name} is not using an immutable digest ref: ${image}" >&2
      exit 1
    fi
  done <<< "$images"
  echo "Immutable digest refs verified."
fi

if kubectl get deployment api-docs-service -n "$namespace" >/dev/null 2>&1; then
  kubectl port-forward -n "$namespace" deployment/api-docs-service 18090:8090 >/tmp/k8s-smoke-portforward.log 2>&1 &
  pf_pid=$!
  cleanup() { kill "$pf_pid" >/dev/null 2>&1 || true; }
  trap cleanup EXIT

  base_url=http://127.0.0.1:18090
  ready=0
  for _ in $(seq 1 30); do
    if curl --silent --fail --output /dev/null "$base_url/actuator/health"; then
      ready=1
      break
    fi
    sleep 2
  done
  if [[ "$ready" -ne 1 ]]; then
    kubectl logs -n "$namespace" deployment/api-docs-service --tail=100 >&2 || true
    echo "api-docs-service did not become healthy within 60 seconds." >&2
    exit 1
  fi

  verify_health_endpoint() {
    local endpoint="$1"
    curl --silent --show-error --fail "$base_url/$endpoint" |
      python3 -c '
import json, sys
health = json.load(sys.stdin)
if health.get("status") != "UP":
    raise SystemExit("Unexpected status for {}: {!r}".format(sys.argv[1], health.get("status")))
print("{} reports UP.".format(sys.argv[1]))
' "$endpoint"
  }
  verify_health_endpoint actuator/health
  verify_health_endpoint actuator/health/liveness
  verify_health_endpoint actuator/health/readiness

  curl --silent --show-error --fail "$base_url/actuator/metrics/jvm.memory.used" |
    python3 -c '
import json, sys
metric = json.load(sys.stdin)
if metric.get("name") != "jvm.memory.used" or not metric.get("measurements"):
    raise SystemExit("JVM memory metric response is missing its name or measurements.")
print("JVM memory metric is available.")
'
fi

echo "Cluster smoke OK."
