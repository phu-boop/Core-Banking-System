# CURRENT_STATUS.md

**Last source/documentation review**: 2027-01-03
**Git branch**: `feat/corporate-approval-core`
**Classification**: PARTIALLY IMPLEMENTED — Phase 7 bounded implementation is present; Phase 8 release readiness remains open.

This is a repository-evidence snapshot, not a live runtime check or a fresh full test run. The newest feature-plan evidence reviewed here is dated 2027-01-02.

## Current phase

Phase 8 — Production Readiness implementation.

Phase 7 is IMPLEMENTED for the documented bounded slice, including channel authorization, Audit, Notification, Reporting and the later portal features recorded in the active January plan.
Phase 8 is PARTIALLY IMPLEMENTED. Local release-readiness work and operational procedures exist, but production approval, live E2E, and several owner decisions remain open.

## Current task

The next verification work is to resolve the default `AccountLifecycleEndpointIntegrationTests` fixture failure noted in the January plan, then run the blocked cross-portal E2E when Cash secrets, Keycloak configuration, and services are available. Production release approval remains blocked on required owner decisions and rehearsal evidence.

## Completed evidence

The entries below are historical evidence records from their respective task snapshots; this document update did not rerun those tests or probes.

- Phase 1: Service template, schema ownership and foundation work.
- Phase 2: Identity, Party, Branch and Corporate bounded first slices.
- Phase 3: Account and Ledger services.
- Phase 4: Retail transfer and Ledger execution.
- Phase 5: Corporate approval and approval-enforced Transfer.
- Phase 6: Provider-neutral Payment sandbox and unresolved-outcome behavior.
- Workspace `./mvnw -B -ntp clean verify`: 104 tests pass, 0 fail after Phase 8 T008.
- Audit module `./mvnw -f services/audit-service/pom.xml test`: 2 tests pass.
- Centralized API Documentation: `./mvnw clean verify` pass; Swagger UI and docs service health/API probes return HTTP 200.
- T004-T006: Account/Transfer channel and owner authorization tests pass.
- T009: Audit PostgreSQL Testcontainers integration passes.
- T010-T013: Notification persistence, mock delivery and tests pass.
- T014-T017: Reporting projection migrations, scoped queries, export deduplication and tests pass.
- T018-T020: processed-event deduplication boundaries and the Phase 7 smoke verdict pass.
- Phase 8 T001-T005: root reactor CI verification, test-count reporting, builds of existing Dockerfiles, release checklist, deployment catalog and actuator probes are implemented.
- Phase 8 T006-T007: local Deployment/Service manifests cover all 12 deployable services; secret references are documented without committing secret resources.
- Phase 8 T008: required datasource/client environment values and nonblank OIDC settings are validated; full workspace verify passes (104 tests, 0 failures).
- Phase 8 T009: CI scans full Git history for secrets with Gitleaks; findings cannot be suppressed by excluding production paths, and PR comments/artifact uploads are disabled.
- Phase 8 T010: focused tests verify Authorization headers and password parameters are absent from request-filter logs in the service template and Identity service; both target modules pass.
- Phase 8 T011: the open-decision register distinguishes the accepted External Secrets Operator integration pattern from the still-open provider and workload-identity choices.
- Phase 8 T012: CI smoke-tests API docs `/actuator/health`, liveness, readiness and JVM memory metrics in the built container; all four probes pass locally.
- Phase 8 T013-T014: alert response, service recovery, and outbox backlog/retry/replay procedures are documented; the outbox runbook explicitly says production publisher/broker operations are not implemented yet.
- Phase 8 T015-T017: owner-input-only SLO/alert/retention target register plus backup/restore and independent rollback rehearsal procedures are documented. No rehearsal evidence is claimed.
- Phase 8 T018: a concurrent duplicate Ledger journal command exposed and fixed a race that previously returned HTTP 500 after a uniqueness conflict; PostgreSQL `ON CONFLICT DO NOTHING` now returns the committed journal without duplicating entries/audit. Ledger suite passes 5 tests.
- Phase 8 T019: documented DR and dependency-failure smoke scenarios with explicit unrun/blocked statuses; broker/outbox test is blocked until those components exist.
- Phase 8 T020: full `./mvnw -B -ntp clean verify` passes 107 tests across 13 service modules, 0 failures/errors/skips; module counts are recorded in the checkpoints.
- Phase 8 T021-T022: security/recovery evidence and smoke verdict document what passed locally and clearly mark unrun production rehearsals/scans; verdict is NOT APPROVED FOR PRODUCTION.
- Commits include `53ff071` for the API docs service and `b459776` for the Audit service.

## Incomplete work

- Live cross-portal E2E remains blocked; the 2027-01-02 preflight recorded empty Cash secrets and no backend/frontend processes listening.
- `AccountLifecycleEndpointIntegrationTests` has a default-guard fixture gap: the January plan records 1/3 failures with an unstubbed Ledger client and 3/3 passing with the guard disabled. Do not report the default suite as green until the fixture/test is corrected and rerun.
- Production interbank provider/settlement, API Gateway, event-broker scope, Kubernetes provider/topology, external secret store, SLOs, retention, RPO/RTO, and rehearsal evidence remain OPEN or UNVERIFIED.
- The local Kubernetes repository has no `cash-service` Deployment/Service manifest; a configured frontend URL alone does not prove Cash is deployable or reachable there.

## Blockers

- API Gateway, event broker and notification provider decisions require owner approval.
- Interbank provider/protocol and settlement/reversal/reconciliation rules require owner approval.
- Production Kubernetes and external secret-store decisions require owner approval.
- Docker availability is required for remaining PostgreSQL integration acceptance gates.

## Working tree

The worktree contains substantial pre-existing implementation and documentation changes. Changes must be preserved and audited individually.

Do not treat historical test totals in the evidence list as a fresh verification. Update this snapshot only after the focused fixture and runtime gates are rerun with recorded evidence.
