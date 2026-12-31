#!/usr/bin/env python3
"""Hermetic T4 test-suite baseline gate (no new dependencies).

Checks JUnit Surefire/Failsafe XML reports against the T3-calibrated baseline in
docs/specs/testing-strategy/t4-test-baseline.json. This is a test-execution
regression signal, not code coverage; JaCoCo floors remain deferred while the
plugin is unavailable in the offline Maven cache.
"""
import argparse
import glob
import json
import os
import sys
import xml.etree.ElementTree as ET
from collections import defaultdict


def collect(root):
    counts = defaultdict(lambda: {"unit": 0, "integration": 0,
                                  "failures": 0, "errors": 0, "skipped": 0})
    classes = set()
    for kind, label in (("surefire", "unit"), ("failsafe", "integration")):
        pattern = os.path.join(root, "**", "target", f"{kind}-reports", "TEST-*.xml")
        for report in sorted(glob.glob(pattern, recursive=True)):
            if ".worktrees" in report.split(os.sep):
                continue
            relative = os.path.relpath(report, root).replace(os.sep, "/")
            module = relative.split("/target/")[0]
            suite = ET.parse(report).getroot()
            row = counts[module]
            row[label] += int(suite.attrib.get("tests", 0))
            row["failures"] += int(suite.attrib.get("failures", 0))
            row["errors"] += int(suite.attrib.get("errors", 0))
            row["skipped"] += int(suite.attrib.get("skipped", 0))
            classes.add(os.path.basename(report)[len("TEST-"):-len(".xml")])
    return counts, classes


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", default=".")
    parser.add_argument("--baseline",
                        default="docs/specs/testing-strategy/t4-test-baseline.json")
    parser.add_argument("--summary", default=os.environ.get("GITHUB_STEP_SUMMARY"))
    args = parser.parse_args()

    baseline_path = (args.baseline if os.path.isabs(args.baseline)
                     else os.path.join(args.root, args.baseline))
    with open(baseline_path, encoding="utf-8") as handle:
        baseline = json.load(handle)

    counts, classes = collect(args.root)
    problems = []
    lines = [
        "### T4 test-suite baseline gate",
        "",
        "Interim coverage-signal floor (JUnit executions + required high-risk test classes); "
        "JaCoCo line/branch floors deferred until available offline.",
        "",
        "| Module | Unit | IT | Floor (unit/IT) | Failures | Errors | Skipped |",
        "|---|---:|---:|---:|---:|---:|---:|",
    ]

    total = 0
    for module in sorted(baseline["modules"]):
        floor = baseline["modules"][module]
        row = counts.get(module)
        if row is None:
            problems.append(f"missing JUnit reports for {module}")
            lines.append(f"| {module} | 0 | 0 | {floor['unit']}/{floor['integration']} | - | - | - |")
            continue
        module_total = row["unit"] + row["integration"]
        total += module_total
        lines.append(
            f"| {module} | {row['unit']} | {row['integration']} | "
            f"{floor['unit']}/{floor['integration']} | "
            f"{row['failures']} | {row['errors']} | {row['skipped']} |"
        )
        if row["unit"] < floor["unit"] or row["integration"] < floor["integration"]:
            problems.append(
                f"{module}: {row['unit']} unit / {row['integration']} IT below "
                f"floor {floor['unit']}/{floor['integration']}"
            )
        for key in ("failures", "errors", "skipped"):
            if row[key] != 0:
                problems.append(f"{module}: {row[key]} {key}")

    for module in sorted(set(counts) - set(baseline["modules"])):
        problems.append(f"unexpected module with JUnit reports: {module}")

    missing_classes = sorted(set(baseline["requiredTestClasses"]) - classes)
    for name in missing_classes:
        problems.append(f"missing required test class: {name}")

    if total < baseline["totalFloor"]:
        problems.append(f"total {total} tests below floor {baseline['totalFloor']}")
    if len(classes) < len(baseline["requiredTestClasses"]):
        lines.append("")
        lines.append(f"Required high-risk test classes: "
                     f"{len(baseline['requiredTestClasses']) - len(missing_classes)}/"
                     f"{len(baseline['requiredTestClasses'])} present.")
    lines.append("")
    lines.append(f"**Total:** {total} tests (floor {baseline['totalFloor']}).")

    if problems:
        lines.extend(["", "### Baseline regressions", ""])
        lines.extend(f"- {problem}" for problem in problems)
    lines.append("")

    report = "\n".join(lines)
    print(report)
    if args.summary:
        with open(args.summary, "a", encoding="utf-8") as summary:
            summary.write(report)
    if problems:
        print("T4 baseline gate FAILED:", file=sys.stderr)
        for problem in problems:
            print(f"- {problem}", file=sys.stderr)
        return 1
    print("T4 baseline gate PASSED.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
