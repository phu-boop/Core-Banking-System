# T001 — Verify route, API, and authorization baseline

**Plan item:** 1.1 · **Requirements:** REQ-001 · **Priority:** P1

## Objective
Rebuild a current, source-anchored capability inventory for all three sidebar menus before implementation work relies on earlier reports.

## Scope and evidence
Inspect the current route/navigation definitions, app BFF handlers, API contract parsers, relevant backend controllers/security policies, tests, build scripts, and Git state. Record each sidebar route, actual API/method/response shape where present, required permission and resource scope, audit/maker-checker requirements, and implementation status.

## Sequence
1. Capture current Git state and preserve unrelated edits.
2. Compare the three current sidebars and dynamic routes to the route inventory in the master plan.
3. Trace every existing live API integration to its backend controller/contract and authorization tests.
4. Reclassify every capability as `IMPLEMENTED IN BACKEND`, `PARTIALLY IMPLEMENTED`, `NOT IMPLEMENTED`, or `NEEDS VERIFICATION`; cite source paths and evidence.
5. Update the master plan and affected task plans when evidence changes.

## Acceptance and validation
- All 20 sidebar destinations have a route, owner task, current state, and backend evidence or an explicit evidence gap.
- No API, permission, scope, or workflow is inferred from a UI label.
- Build/test commands and legacy app boundaries are recorded.
- Review `git diff --check`; do not change application code in this baseline task.
