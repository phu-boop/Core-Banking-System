# T005 — Establish frontend quality and runtime gates

**Plan item:** 1.5 · **Requirements:** REQ-005 · **Priority:** P1

## Objective
Define and run repeatable checks for route coverage, behavior, security-sensitive boundaries, accessibility, and runtime integration.

## Sequence
1. Inventory the actual root/workspace and per-app test, lint, typecheck, build, and browser commands.
2. Add focused tests only for changed behavior and API contract/error boundaries.
3. Verify every sidebar link resolves and every unsupported route remains blocked without mutation controls/API calls.
4. Add authenticated browser checks when a safe test identity/environment exists; otherwise document the limitation.
5. Capture commands, results, environment assumptions, and outstanding verification gaps in the final report.

## Acceptance
- All three app scripts have reproducible pass/fail results and test failures are not hidden.
- Protected routes, login/logout, forbidden state, validation, loading/error/empty states, and sidebar destinations are exercised.
- Keyboard, narrow viewport, and automated accessibility checks are included where tooling supports them.
- Live integration limitations are labeled `NOT VERIFIED`.
