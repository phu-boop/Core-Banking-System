# T006 — Plan independent deployment and legacy migration

**Plan item:** 1.6 · **Requirements:** REQ-006 · **Priority:** P2

## Objective
Keep each channel independently deployable and retain a safe rollback path from the existing frontend.

## Sequence
1. Verify app-specific build/start commands, ports, runtime environment variables, health/readiness needs, and origin configuration.
2. Document per-app Keycloak callback/logout URLs and secret management requirements without including secret values.
3. Verify shared workspace build behavior and deployment artifact isolation.
4. Define migration gates: route parity, runtime/API evidence, operational ownership, rollback, and legacy removal approval.
5. Retain all legacy routes until the replacement has been accepted.

## Acceptance
- Each app can be built and started independently using documented environment configuration.
- No new gateway is introduced solely for frontend routing.
- Legacy migration and rollback decisions are explicit and evidence-based.
- Deployment configuration is not reported as production-ready without environment verification.
