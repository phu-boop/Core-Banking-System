#!/usr/bin/env python3
"""Release Go/No-Go evidence gate.

This script performs local, hermetic evidence checks only. It does not contact
GitHub, Kubernetes, a secret store, or a production environment.
"""
import argparse
import glob
import json
import os
import re
import sys
import xml.etree.ElementTree as ET


SHA_RE = re.compile(r"^sha256:[0-9a-f]{64}$")
REF_RE = re.compile(
    r"^ghcr\.io/[a-z0-9][a-z0-9._-]*/"
    r"[a-z0-9][a-z0-9._-]*@sha256:[0-9a-f]{64}$"
)
SECRET_KEY_RE = re.compile(
    r"(?i)(password|secret|token|client_secret|api[_-]?key)\s*[:=]\s*"
)
SECRET_VALUE_RE = re.compile(
    r"(?i)(replace-with|example-secret|changeme|dummy-secret|<.*secret.*>)"
)


def collect_junit(root):
    failures = 0
    errors = 0
    tests = 0
    reports = 0
    for kind in ("surefire", "failsafe"):
        pattern = os.path.join(root, "**", "target", f"{kind}-reports", "TEST-*.xml")
        for path in glob.glob(pattern, recursive=True):
            if ".worktrees" in path.split(os.sep):
                continue
            try:
                suite = ET.parse(path).getroot()
            except ET.ParseError as exc:
                return None, [f"invalid JUnit report {path}: {exc}"]
            reports += 1
            tests += int(suite.attrib.get("tests", 0))
            failures += int(suite.attrib.get("failures", 0))
            errors += int(suite.attrib.get("errors", 0))
    return {
        "reports": reports,
        "tests": tests,
        "failures": failures,
        "errors": errors,
    }, []


def validate_digest_artifact(path):
    problems = []
    if not path:
        return problems
    if not os.path.isfile(path):
        return [f"missing digest artifact: {path}"]
    try:
        with open(path, encoding="utf-8") as handle:
            data = json.load(handle)
    except (OSError, json.JSONDecodeError) as exc:
        return [f"invalid digest artifact: {exc}"]

    images = data.get("images")
    if not isinstance(images, dict) or not images:
        return ["digest artifact has no images map"]

    git_sha = data.get("git_sha")
    if not isinstance(git_sha, str) or not re.match(r"^[0-9a-f]{40}$", git_sha):
        problems.append("digest artifact has invalid git_sha")

    for service, metadata in sorted(images.items()):
        if not isinstance(metadata, dict):
            problems.append(f"{service}: invalid image metadata")
            continue
        ref = str(metadata.get("immutable_ref", ""))
        digest = str(metadata.get("digest", ""))
        if not REF_RE.match(ref):
            problems.append(f"{service}: invalid immutable_ref")
        if not SHA_RE.match(digest):
            problems.append(f"{service}: invalid digest")
        if ref and digest and ref != f"{metadata.get('image')}@{digest}":
            problems.append(f"{service}: immutable_ref does not match image/digest")
    return problems


def scan_manifest_secrets(root):
    problems = []
    patterns = (
        os.path.join(root, "deploy", "kubernetes", "**", "*.yaml"),
        os.path.join(root, "deploy", "kubernetes", "**", "*.yml"),
        os.path.join(root, "deploy", "local", "**", "*.yaml"),
        os.path.join(root, "deploy", "local", "**", "*.yml"),
    )
    checked = set()
    for pattern in patterns:
        for path in glob.glob(pattern, recursive=True):
            if path in checked:
                continue
            checked.add(path)
            try:
                with open(path, encoding="utf-8") as handle:
                    text = handle.read()
            except OSError as exc:
                problems.append(f"cannot read manifest {path}: {exc}")
                continue
            for line_number, line in enumerate(text.splitlines(), 1):
                stripped = line.strip()
                if SECRET_KEY_RE.search(stripped) and not stripped.lstrip().startswith("#"):
                    if SECRET_VALUE_RE.search(stripped):
                        problems.append(
                            f"secret-like value in manifest {path}:{line_number}"
                        )
    return problems


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", default=".")
    parser.add_argument("--digests")
    parser.add_argument("--summary", default=os.environ.get("GITHUB_STEP_SUMMARY"))
    args = parser.parse_args()

    problems = []
    junit, junit_errors = collect_junit(args.root)
    if junit_errors:
        problems.extend(junit_errors)
    elif junit["reports"] == 0:
        problems.append("no JUnit Surefire/Failsafe reports found")
    elif junit["failures"] or junit["errors"]:
        problems.append(
            f"JUnit failures={junit['failures']} errors={junit['errors']}"
        )

    problems.extend(validate_digest_artifact(args.digests))
    if not args.digests:
        problems.append(
            "immutable digest artifact not provided; "
            "release cannot be considered deployable"
        )
    problems.extend(scan_manifest_secrets(args.root))

    lines = [
        "### Release Go/No-Go evidence gate",
        "",
        "| Evidence | Result |",
        "|---|---|",
    ]
    if junit:
        lines.append(
            f"| JUnit reports | {junit['reports']} reports, "
            f"{junit['tests']} tests, {junit['failures']} failures, "
            f"{junit['errors']} errors |"
        )
    else:
        lines.append("| JUnit reports | unavailable |")
    lines.append(
        "| Immutable digests | "
        f"{'provided' if args.digests else 'not provided'} |"
    )
    lines.append("| Manifest secret scan | checked |")
    lines.append("")

    if problems:
        lines.extend(["**Decision: NO-GO**", "", "### Blocking findings", ""])
        lines.extend(f"- {problem}" for problem in problems)
    else:
        lines.extend(["**Decision: GO**", "",
                      "All available hermetic evidence checks passed."])
    report = "\n".join(lines) + "\n"
    print(report)
    if args.summary:
        with open(args.summary, "a", encoding="utf-8") as handle:
            handle.write(report)

    if problems:
        print("Release Go/No-Go gate FAILED:", file=sys.stderr)
        for problem in problems:
            print(f"- {problem}", file=sys.stderr)
        return 1
    print("Release Go/No-Go gate PASSED.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
