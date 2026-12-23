# 002 — Legacy Blocked Placeholders

## Summary

Removed unverified legacy roadmap entries and replaced dashboard placeholders with links to verified account, internal-transfer, and notification workflows.

## Deliverables

- [batch-report.yaml](./batch-report.yaml) — implementation and verification report
- [checkpoints/tasks-to-impl.yaml](./checkpoints/tasks-to-impl.yaml) — task traceability checkpoint

## Upstream Artifacts Consumed

- `.github/modernize/blocked-features-end-to-end/plan.md` — legacy placeholder scope and verified capability boundaries
- `.github/modernize/blocked-features-end-to-end/.metadata/tasks.json` — task 002 requirements and success criteria

## Evidence Mapping

- `plan.md#Legacy placeholders` → removed unavailable navigation entries and disabled approval/report placeholders
- `plan.md#Dashboard activity and quick actions` → removed disabled actions; kept an honest empty-history state and linked only to existing routes
- `tasks.json#002-legacy-blocked-placeholders` → navigation and dashboard changes plus passing tests/build

## Test Results

- Command: `npm test --prefix frontend`
- Passed: 65
- Failed: 0
- Skipped: 0
- Command: `npm run lint --prefix frontend`
- Passed: yes
- Failed: 0
- Command: production-safe mock build
- Passed: yes
