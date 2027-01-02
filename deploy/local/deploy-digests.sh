#!/usr/bin/env bash
# Deploy immutable GHCR digests into the local Kubernetes cluster.
# Không chạy migration, không đổi DNS/Tunnel, không đụng DB.
# State bền vững nằm NGOÀI $GITHUB_WORKSPACE để `actions/checkout` (clean: true) không xoá.
# Usage:
#   bash deploy/local/deploy-digests.sh <image-digests.json> [--state-file <path>] [--rollback-on-failure]
#   bash deploy/local/deploy-digests.sh --rollback [--tx-id <tx_id>] [--state-file <path>]
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
namespace="${NAMESPACE:-core-banking}"
legacy_state_file="${repo_root}/deploy/local/deployments-state.json"
default_state_dir="${XDG_STATE_HOME:-$HOME/.local/state}/core-banking-cd"
state_file="${CD_STATE_FILE:-${default_state_dir}/deployments-state.json}"

usage() {
  echo "Usage: $0 <image-digests.json | --rollback> [--tx-id <id>] [--state-file <path>] [--rollback-on-failure]" >&2
}

rollback=0
rollback_on_failure=0
tx_id=""
digests_file=""
state_override=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --rollback)
      rollback=1; shift ;;
    --rollback-on-failure)
      rollback_on_failure=1; shift ;;
    --tx-id)
      [[ $# -ge 2 ]] || { usage; exit 2; }
      tx_id="$2"; shift 2 ;;
    --state-file)
      [[ $# -ge 2 ]] || { usage; exit 2; }
      state_file="$2"; state_override=1; shift 2 ;;
    -*)
      echo "Unknown option: $1" >&2; usage; exit 2 ;;
    *)
      [[ -z "$digests_file" ]] || { usage; exit 2; }
      digests_file="$1"; shift ;;
  esac
done

if [[ "$rollback" -eq 1 ]]; then
  if [[ -n "$digests_file" || "$rollback_on_failure" -eq 1 ]]; then
    usage; exit 2
  fi
elif [[ -z "$digests_file" ]]; then
  usage; exit 2
fi

require_cmd() {
  command -v "$1" >/dev/null 2>&1 || { echo "Missing required command: $1" >&2; exit 1; }
}
require_cmd kubectl
require_cmd python3

python3 - "$digests_file" "$namespace" "$state_file" "$legacy_state_file" \
  "$rollback" "$rollback_on_failure" "$tx_id" "$state_override" <<'PY'
import datetime
import fcntl
import json
import os
import re
import subprocess
import sys
import time
import uuid

digests_file, ns, state_file, legacy_state_file, rollback_s, auto_rollback_s, tx_id_arg, state_override_s = sys.argv[1:9]
rollback = rollback_s == "1"
auto_rollback = auto_rollback_s == "1"
state_override = state_override_s == "1"

EXPECTED_WORKLOADS = {
    "identity-service", "identity-provisioner", "party-service", "branch-service",
    "corporate-service", "account-service", "ledger-service", "transfer-service",
    "payment-service", "audit-service", "notification-service", "reporting-service",
    "api-docs-service", "internet-banking", "admin-portal", "teller-portal",
}
SHA_RE = re.compile(r"^[0-9a-f]{40}$")
DIGEST_RE = re.compile(r"^sha256:[0-9a-f]{64}$")
REF_RE = re.compile(r"^ghcr\.io/[a-z0-9][a-z0-9._-]*/[a-z0-9][a-z0-9._-]*@sha256:[0-9a-f]{64}$")
LOCAL_CI_RE = re.compile(r"^core-banking/[a-z0-9][a-z0-9._-]*:ci$")
IN_PROGRESS = {"PREFLIGHT", "IN_PROGRESS", "ROLLBACK_IN_PROGRESS"}
UNRESOLVED = {"FAILED", "ROLLBACK_FAILED"}


def now():
    return datetime.datetime.now(datetime.timezone.utc).isoformat()


def error(message):
    print("::error::" + message, file=sys.stderr)


def acquire_lock(path):
    directory = os.path.dirname(os.path.abspath(path))
    os.makedirs(directory, mode=0o700, exist_ok=True)
    fd = os.open(path + ".lock", os.O_CREAT | os.O_RDWR, 0o600)
    deadline = time.monotonic() + 60.0
    while True:
        try:
            fcntl.flock(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
            return fd
        except BlockingIOError:
            if time.monotonic() >= deadline:
                os.close(fd)
                raise SystemExit("Timed out waiting for deployment state lock: " + path + ".lock")
            time.sleep(0.2)


def atomic_write_json(path, obj):
    directory = os.path.dirname(os.path.abspath(path))
    os.makedirs(directory, mode=0o700, exist_ok=True)
    tmp = path + ".tmp." + str(os.getpid())
    payload = (json.dumps(obj, indent=2, sort_keys=True) + "\n").encode("utf-8")
    fd = os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    try:
        os.write(fd, payload)
        os.fsync(fd)
    finally:
        os.close(fd)
    os.replace(tmp, path)
    dir_fd = os.open(directory, os.O_RDONLY)
    try:
        os.fsync(dir_fd)
    finally:
        os.close(dir_fd)


def new_tx(kind, status):
    stamp = datetime.datetime.now(datetime.timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    return {
        "tx_id": f"{stamp}-{uuid.uuid4().hex[:8]}",
        "kind": kind,
        "status": status,
        "namespace": ns,
        "started_at": now(),
        "finished_at": None,
        "cd_run_id": os.environ.get("GITHUB_RUN_ID", "manual"),
        "actor": os.environ.get("GITHUB_ACTOR", "local"),
        "publish_run_id": os.environ.get("PUBLISH_RUN_ID"),
        "ci_run_id": os.environ.get("CI_RUN_ID"),
        "git_sha": None,
        "rollback_of": None,
        "previous_images": {},
        "target_images": {},
        "workloads": {},
        "rollback": {"attempted": False, "status": None, "errors": []},
    }


def history_entry(tx):
    return {
        "tx_id": tx["tx_id"],
        "kind": tx["kind"],
        "status": tx["status"],
        "namespace": tx.get("namespace"),
        "started_at": tx.get("started_at"),
        "finished_at": tx.get("finished_at"),
        "cd_run_id": tx.get("cd_run_id"),
        "actor": tx.get("actor"),
        "publish_run_id": tx.get("publish_run_id"),
        "ci_run_id": tx.get("ci_run_id"),
        "git_sha": tx.get("git_sha"),
        "rollback_of": tx.get("rollback_of"),
        "previous_images": dict(tx.get("previous_images", {})),
        "target_images": dict(tx.get("target_images", {})),
        "workloads": {k: dict(v) for k, v in tx.get("workloads", {}).items()},
        "rollback": dict(tx.get("rollback", {})),
    }


def append_history(state, tx):
    history = state.setdefault("history", [])
    history.append(history_entry(tx))
    state["history"] = history[-20:]


def save(state):
    state["updated_at"] = now()
    atomic_write_json(state_file, state)


def load_state():
    if not os.path.isfile(state_file):
        if state_override:
            raise SystemExit("State file not found: " + state_file)
        if not os.path.isfile(legacy_state_file):
            return {"schema_version": 2, "namespace": ns, "updated_at": now(),
                    "active_tx": None, "history": []}
        # Chuyển đổi một lần từ state legacy trong workspace (CHỈ ĐỌC, không xoá/sửa file cũ).
        try:
            with open(legacy_state_file, encoding="utf-8") as f:
                legacy = json.load(f)
        except (OSError, ValueError) as exc:
            raise SystemExit(f"Invalid legacy state file {legacy_state_file}: {exc}")
        previous = legacy.get("previous") or {}
        current = legacy.get("current") or {}
        state = {"schema_version": 2, "namespace": ns, "updated_at": now(),
                 "active_tx": None, "history": []}
        if isinstance(previous, dict) and isinstance(current, dict) and previous and current:
            tx = new_tx("deploy", "SUCCEEDED")
            stamp = legacy.get("deployed_at") or tx["started_at"]
            tx["started_at"] = tx["finished_at"] = stamp
            tx["git_sha"] = legacy.get("git_sha")
            tx["previous_images"] = dict(previous)
            tx["target_images"] = dict(current)
            tx["workloads"] = {
                svc: {"previous": previous[svc], "target": current.get(svc),
                      "status": "READY", "error": None, "updated_at": stamp}
                for svc in sorted(previous)
            }
            append_history(state, tx)
        save(state)
        print(f"Migrated legacy state {legacy_state_file} -> {state_file} (legacy file untouched)")
        return state
    try:
        with open(state_file, encoding="utf-8") as f:
            state = json.load(f)
    except (OSError, ValueError) as exc:
        raise SystemExit(f"Invalid state file {state_file}: {exc}")
    if not isinstance(state, dict) or state.get("schema_version") != 2:
        raise SystemExit(f"Unsupported state schema in {state_file}")
    if state.get("namespace") != ns:
        raise SystemExit(f"State namespace {state.get('namespace')!r} != {ns!r}")
    if not isinstance(state.get("history"), list) or "active_tx" not in state:
        raise SystemExit(f"Malformed state file {state_file}")
    return state


def kubectl(*args):
    return subprocess.run(["kubectl", *args], check=True, text=True, capture_output=True)


def get_image(service):
    return kubectl("get", f"deployment/{service}", "-n", ns,
                   "-o", "jsonpath={.spec.template.spec.containers[0].image}").stdout.strip()


def validate_ref(service, ref, allow_local_ci=False):
    if not isinstance(ref, str) or not ref or any(ch.isspace() for ch in ref):
        raise SystemExit(f"Invalid image reference for {service}: {ref!r}")
    if REF_RE.match(ref):
        return
    if allow_local_ci and LOCAL_CI_RE.match(ref):
        return
    raise SystemExit(f"Invalid immutable reference for {service}: {ref!r}")


def mark(tx, service, status, err=None):
    workload = tx["workloads"][service]
    workload["status"] = status
    workload["error"] = err
    workload["updated_at"] = now()


def do_rollback(state, explicit_tx_id=None, reason="manual"):
    active = state.get("active_tx")
    if active and active.get("status") in IN_PROGRESS:
        error(f"Transaction {active['tx_id']} is in progress ({active['status']}); refuse rollback.")
        raise SystemExit(1)

    if explicit_tx_id:
        if active:
            if active.get("tx_id") != explicit_tx_id:
                error(f"Unresolved transaction {active['tx_id']} ({active['status']}) must be handled first.")
                raise SystemExit(1)
            tx = active
        else:
            tx = next((t for t in state.get("history", []) if t.get("tx_id") == explicit_tx_id), None)
            if tx is None:
                raise SystemExit(f"Transaction {explicit_tx_id} not found in state {state_file}")
        if active is None:
            # Rollback chủ động của một tx đã hoàn thành → tạo tx rollback mới, giữ nguyên lịch sử.
            previous = tx.get("previous_images") or {}
            target_images = tx.get("target_images") or {}
            changed = sorted(
                svc for svc in previous
                if (svc not in (tx.get("workloads") or {})
                    or tx["workloads"][svc].get("status") != "PENDING")
            ) or sorted(previous)
            rb = new_tx("rollback", "ROLLBACK_IN_PROGRESS")
            rb["rollback_of"] = tx["tx_id"]
            rb["namespace"] = ns
            rb["git_sha"] = tx.get("git_sha")
            rb["previous_images"] = dict(previous)
            rb["target_images"] = dict(target_images)
            rb["workloads"] = {
                svc: {"previous": previous[svc], "target": target_images.get(svc),
                      "status": "PENDING", "error": None, "updated_at": rb["started_at"]}
                for svc in changed
            }
            rb["rollback"]["attempted"] = True
            rb["rollback"]["reason"] = reason
            state["active_tx"] = rb
            tx = rb
    elif active and active.get("status") in UNRESOLVED:
        # Đúng tx deploy thất bại → previous_images của CHÍNH nó, không phải previous của tx cũ.
        tx = active
    else:
        tx = next((t for t in reversed(state.get("history", [])) if t.get("previous_images")), None)
        if tx is None:
            raise SystemExit("No transaction with previous_images recorded in state.")
        return do_rollback(state, tx["tx_id"], reason)

    if tx.get("namespace", ns) != ns:
        raise SystemExit(f"Transaction namespace {tx.get('namespace')!r} != {ns!r}")
    previous = tx.get("previous_images") or {}
    if not isinstance(previous, dict) or not previous:
        raise SystemExit(f"Transaction {tx['tx_id']} has no previous_images recorded.")
    for svc, img in sorted(previous.items()):
        validate_ref(svc, img, allow_local_ci=True)

    workloads = tx.get("workloads") or {}
    changed = sorted(
        svc for svc in previous
        if (svc not in workloads or workloads[svc].get("status") != "PENDING")
    ) or sorted(previous)

    tx["status"] = "ROLLBACK_IN_PROGRESS"
    tx.setdefault("rollback", {"attempted": False, "status": None, "errors": []})
    tx["rollback"]["attempted"] = True
    tx["rollback"]["reason"] = reason
    save(state)  # checkpoint trước mutate

    errors = []
    for svc in changed:
        target = previous[svc]
        try:
            kubectl("set", "image", f"deployment/{svc}", f"{svc}={target}", "-n", ns)
            kubectl("rollout", "status", f"deployment/{svc}", "-n", ns, "--timeout=300s")
            if svc in tx.get("workloads", {}):
                mark(tx, svc, "ROLLED_BACK")
            print(f"Rolled back {svc} -> {target}")
        except subprocess.CalledProcessError as exc:
            errors.append(f"{svc}: {exc}")
            if svc in tx.get("workloads", {}):
                mark(tx, svc, "ROLLBACK_FAILED", str(exc))
            error(f"Rollback failed for {svc}: {exc}")
        tx["rollback"]["errors"] = list(errors)
        save(state)  # checkpoint sau từng workload, kể cả khi lỗi

    if errors:
        tx["status"] = "ROLLBACK_FAILED"
        tx["rollback"]["status"] = "FAILED"
        tx["finished_at"] = now()
        save(state)  # giữ active_tx để chặn deploy mới chồng lên trạng thái mixed
        error(f"Rollback incomplete (tx_id={tx['tx_id']}); {len(errors)} workload(s) failed.")
        error("Kiểm tra: bash deploy/local/k8s-status.sh; có thể cần kubectl rollout undo thủ công.")
        raise SystemExit(1)

    tx["status"] = "ROLLED_BACK"
    tx["rollback"]["status"] = "SUCCEEDED"
    tx["finished_at"] = now()
    append_history(state, tx)
    state["active_tx"] = None
    save(state)
    print(f"Rollback complete for tx_id={tx['tx_id']} ({len(changed)} workloads; database state was NOT changed).")


def do_deploy(state):
    active = state.get("active_tx")
    if active:
        error(f"Unfinished transaction {active['tx_id']} ({active['status']}). "
              f"Resolve first: bash deploy/local/deploy-digests.sh --rollback --tx-id {active['tx_id']} "
              f"--state-file {state_file}")
        raise SystemExit(1)

    try:
        with open(digests_file, encoding="utf-8") as f:
            data = json.load(f)
    except (OSError, ValueError) as exc:
        raise SystemExit(f"Invalid digests file {digests_file}: {exc}")
    images = data.get("images")
    if not isinstance(images, dict):
        raise SystemExit("image-digests.json has no 'images' map.")
    git_sha = data.get("git_sha")
    if not isinstance(git_sha, str) or not SHA_RE.match(git_sha):
        raise SystemExit("image-digests.json has missing or invalid git_sha.")
    for svc in sorted(EXPECTED_WORKLOADS):
        if svc not in images:
            raise SystemExit(f"Missing expected workload in image-digests.json: {svc}")
        meta = images[svc]
        if not isinstance(meta, dict):
            raise SystemExit(f"{svc}: invalid metadata")
        ref, digest = meta.get("immutable_ref"), meta.get("digest")
        validate_ref(svc, ref)
        if not isinstance(digest, str) or not DIGEST_RE.match(digest):
            raise SystemExit(f"{svc}: invalid digest {digest!r}")
        if ref != f"{meta.get('image')}@{digest}":
            raise SystemExit(f"{svc}: immutable_ref != image@digest")
        if meta.get("git_sha") != git_sha:
            raise SystemExit(f"{svc}: per-service git_sha mismatch")

    deployed = set(
        kubectl("get", "deployments", "-n", ns,
                "-o", "jsonpath={.items[*].metadata.name}").stdout.split()
    )
    missing = sorted(EXPECTED_WORKLOADS - deployed)
    if missing:
        raise SystemExit("Missing Deployments in namespace " + ns + ": " + ", ".join(missing))
    targets = {svc: images[svc]["immutable_ref"] for svc in sorted(EXPECTED_WORKLOADS)}
    skipped = sorted(set(images) - EXPECTED_WORKLOADS)
    if skipped:
        print("Skipping images without a Deployment: " + ", ".join(skipped))

    # Chụp đúng image hiện tại của mọi workload TRƯỚC lệnh mutate đầu tiên.
    previous = {svc: get_image(svc) for svc in targets}
    for svc, img in sorted(previous.items()):
        if not img:
            raise SystemExit(f"Could not read current image of deployment/{svc}")

    tx = new_tx("deploy", "PREFLIGHT")
    tx["git_sha"] = git_sha
    tx["ci_run_id"] = data.get("ci_run_id")
    tx["previous_images"] = dict(previous)
    tx["target_images"] = dict(targets)
    tx["workloads"] = {
        svc: {"previous": previous[svc], "target": targets[svc],
              "status": "PENDING", "error": None, "updated_at": tx["started_at"]}
        for svc in targets
    }
    state["active_tx"] = tx
    save(state)  # >>> CHECKPOINT BẮT BUỘC TRƯỚC `kubectl set image` <<<
    tx["status"] = "IN_PROGRESS"
    save(state)

    try:
        for svc, ref in targets.items():
            kubectl("set", "image", f"deployment/{svc}", f"{svc}={ref}", "-n", ns)
            mark(tx, svc, "IMAGE_SET")
            save(state)
        for svc in targets:
            kubectl("rollout", "status", f"deployment/{svc}", "-n", ns, "--timeout=300s")
            mark(tx, svc, "READY")
            save(state)
        tx["status"] = "SUCCEEDED"
        tx["finished_at"] = now()
        append_history(state, tx)
        state["active_tx"] = None
        save(state)
        print(f"Deployed {len(targets)} immutable images; tx_id={tx['tx_id']}; state={state_file}")
    except subprocess.CalledProcessError as exc:
        failed_svc = ""
        match = re.search(r"deployment/([a-z0-9-]+)", " ".join(str(arg) for arg in exc.cmd))
        if match and match.group(1) in tx["workloads"]:
            failed_svc = match.group(1)
        if failed_svc:
            mark(tx, failed_svc, "FAILED", str(exc))
        tx["status"] = "FAILED"
        tx["finished_at"] = now()
        save(state)
        error(f"Deploy failed (tx_id={tx['tx_id']}, svc={failed_svc or 'unknown'}): {exc}")
        if auto_rollback:
            print("Auto rollback enabled; restoring previous images...")
            do_rollback(state, tx["tx_id"], "auto: failed deploy")
        else:
            error(f"Không tự rollback. Chạy: bash deploy/local/deploy-digests.sh --rollback "
                  f"--tx-id {tx['tx_id']} --state-file {state_file}")
        raise SystemExit(1)


lock_fd = acquire_lock(state_file)
try:
    state = load_state()
    if rollback:
        do_rollback(state, tx_id_arg or None)
    else:
        do_deploy(state)
finally:
    fcntl.flock(lock_fd, fcntl.LOCK_UN)
    os.close(lock_fd)
PY
