#!/usr/bin/env bash
# Read-only: kiểm tra phạm vi Tunnel (D6) trước khi bật cloudflared.
# Không đụng cluster, Cloudflare hay DNS.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
python3 - "$repo_root" <<'PY'
import json, re, sys, yaml
from pathlib import Path

root = Path(sys.argv[1])
kustomization = (root / "deploy/kubernetes/local/kustomization.yaml").read_text()
np = yaml.safe_load((root / "deploy/kubernetes/local/cloudflared-network-policy.yaml").read_text())
cf = (root / "deploy/kubernetes/local/cloudflared.yaml").read_text()
hosts = json.loads((root / "deploy/local/cloudflare-tunnel-hostnames.example.json").read_text())
setup = (root / "deploy/local/setup-minikube-local.sh").read_text()

issues = []
enabled = [line for line in kustomization.splitlines()
           if re.match(r"\s*-\s*cloudflared(-network-policy)?\.yaml\s*$", line)]
if enabled:
    print("cloudflared: ENABLED in kustomization.yaml")
    if "cloudflare-tunnel-token" not in setup:
        issues.append("cloudflared enabled but setup-minikube-local.sh does not create cloudflare-tunnel-token")
else:
    print("cloudflared: DISABLED by default (safe until D6/D7 approved)")

if "cloudflare-tunnel-token" not in cf or "TUNNEL_TOKEN" not in cf:
    issues.append("cloudflared.yaml missing TUNNEL_TOKEN secretKeyRef")
if "--no-autoupdate" not in cf or "automountServiceAccountToken: false" not in cf:
    issues.append("cloudflared.yaml missing hardening flags")

egress = np["spec"]["egress"]
ports = set()
pod_values = set()
for rule in egress:
    for p in rule.get("ports", []):
        ports.add(p.get("port"))
    for to in rule.get("to", []):
        for expr in to.get("podSelector", {}).get("matchExpressions", []):
            pod_values.update(expr.get("values", []))
print("NetworkPolicy egress pod allowlist:", sorted(pod_values))
print("NetworkPolicy egress ports:", sorted(p for p in ports if p))
expected = {"internet-banking", "admin-portal", "teller-portal"}
if pod_values != expected:
    issues.append(f"Egress pod allowlist must be exactly {sorted(expected)}, got {sorted(pod_values)}")
for forbidden in ("postgres", "kafka", "keycloak", "actuator", "api-docs-service", "notification-service"):
    if forbidden in pod_values:
        issues.append("Forbidden egress target: " + forbidden)

for entry in hosts.get("public_hostnames", []):
    hostname = entry["hostname"]
    if "*" in hostname:
        issues.append("Wildcard public hostname is not allowed: " + hostname)
    service = entry["service"]
    if not (service.startswith("http://internet-banking:3000") or
            service.startswith("http://admin-portal:3001") or
            service.startswith("http://teller-portal:3002") or
            service.startswith("http://keycloak:8180")):
        issues.append("Unexpected tunnel target: " + service)
for must_block in ("postgres:5432", "kafka:9094", "kafka-ui:8080", "*/actuator/*", "keycloak:8180/admin"):
    if must_block not in hosts.get("explicitly_not_exposed", []):
        issues.append("Missing explicit deny entry: " + must_block)

print()
if issues:
    print("TUNNEL SCOPE FAILED:")
    for i in issues:
        print(" -", i)
    raise SystemExit(1)
print("Tunnel scope OK: outbound-only, 3 frontend ClusterIP (+ optional keycloak:8180 realm-only).")
print("Remember: URL path restrictions (/admin, /realms/master) must be set on Cloudflare dashboard.")
PY
