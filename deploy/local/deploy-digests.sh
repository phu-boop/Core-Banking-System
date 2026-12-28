#!/usr/bin/env bash
# Deploy immutable GHCR digests into the local Kubernetes cluster.
# Không chạy migration, không auto rollback, không đổi DNS/Tunnel.
# Usage:
#   bash deploy/local/deploy-digests.sh path/to/image-digests.json
#   bash deploy/local/deploy-digests.sh --rollback
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
namespace="${NAMESPACE:-core-banking}"
state_file="${repo_root}/deploy/local/deployments-state.json"
rollback=0

if [[ "${1:-}" == "--rollback" ]]; then
  rollback=1
elif [[ $# -ne 1 ]]; then
  echo "Usage: $0 <image-digests.json | --rollback>" >&2
  exit 2
fi

require_cmd() {
  command -v "$1" >/dev/null 2>&1 || { echo "Missing required command: $1" >&2; exit 1; }
}
require_cmd kubectl
require_cmd python3

if [[ "$rollback" -eq 1 ]]; then
  [[ -f "$state_file" ]] || { echo "State file not found: $state_file" >&2; exit 1; }
  python3 - "$state_file" "$namespace" <<'PY'
import json, subprocess, sys
state = json.load(open(sys.argv[1], encoding="utf-8"))
ns = sys.argv[2]
previous = state.get("previous", {})
if not previous:
    raise SystemExit("No previous images recorded in state file.")
for service, image in sorted(previous.items()):
    subprocess.run(["kubectl", "set", "image", f"deployment/{service}", f"{service}={image}", "-n", ns], check=True)
    subprocess.run(["kubectl", "rollout", "status", f"deployment/{service}", "-n", ns, "--timeout=300s"], check=True)
    print(f"Rolled back {service} -> {image}")
PY
  echo "Rollback complete (database state was NOT changed)." >&2
  exit 0
fi

digests_file="$1"
[[ -f "$digests_file" ]] || { echo "Digests file not found: $digests_file" >&2; exit 1; }

python3 - "$digests_file" "$namespace" "$state_file" <<'PY'
import datetime, json, subprocess, sys

digests_file, ns, state_file = sys.argv[1:4]
data = json.load(open(digests_file, encoding="utf-8"))
images = data.get("images", {})
if not images:
    raise SystemExit("image-digests.json has no 'images' entries.")
for service, meta in sorted(images.items()):
    ref = meta.get("immutable_ref", "")
    digest = meta.get("digest", "")
    if not ref.startswith("ghcr.io/") or "@sha256:" not in ref or not digest.startswith("sha256:"):
        raise SystemExit(f"Invalid immutable reference for {service}: {ref!r}")

# image-digests.json chứa cả image không có Deployment (vd. service-template).
# Chỉ deploy những entry có Deployment tương ứng trong namespace.
deployed_names = set(
    subprocess.check_output(
        ["kubectl", "get", "deployments", "-n", ns, "-o", "jsonpath={.items[*].metadata.name}"],
        text=True,
    ).split()
)
targets = {svc: meta for svc, meta in images.items() if svc in deployed_names}
skipped = sorted(set(images) - set(targets))
if skipped:
    print("Skipping images without a Deployment: " + ", ".join(skipped))
if not targets:
    raise SystemExit("No published image matched a Deployment in namespace " + ns)

previous = {}
for service in sorted(targets):
    current = subprocess.check_output(
        ["kubectl", "get", f"deployment/{service}", "-n", ns,
         "-o", "jsonpath={.spec.template.spec.containers[0].image}"],
        text=True,
    ).strip()
    previous[service] = current

current = {}
try:
    for service, meta in sorted(targets.items()):
        ref = meta["immutable_ref"]
        subprocess.run(
            ["kubectl", "set", "image", f"deployment/{service}", f"{service}={ref}", "-n", ns],
            check=True,
        )
        current[service] = ref
    for service in sorted(targets):
        subprocess.run(
            ["kubectl", "rollout", "status", f"deployment/{service}", "-n", ns, "--timeout=300s"],
            check=True,
        )
except subprocess.CalledProcessError as exc:
    print(f"::error::Deploy failed ({exc}); no automatic rollback was performed.", file=sys.stderr)
    print("Review 'kubectl get pods -n " + ns + "' and use --rollback explicitly if needed.", file=sys.stderr)
    raise

state = {
    "deployed_at": datetime.datetime.now(datetime.timezone.utc).isoformat(),
    "git_sha": data.get("git_sha"),
    "previous": previous,
    "current": current,
}
with open(state_file, "w", encoding="utf-8") as f:
    json.dump(state, f, indent=2, sort_keys=True)
    f.write("\n")
print(f"Deployed {len(current)} immutable images; state saved to {state_file}")
PY
