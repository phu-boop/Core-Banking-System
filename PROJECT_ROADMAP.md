# PROJECT_ROADMAP.md

**Last reviewed:** 2027-01-03.

## Mục tiêu dự án

Xây dựng hệ thống Core Banking MVP cho Retail và Corporate Banking bằng kiến trúc microservices Java 21/Spring Boot 3, với:

- Identity, Party/Customer, Organization, Branch và Corporate authorization.
- Account và Ledger double-entry làm nguồn chuẩn nghiệp vụ tài chính.
- Retail internal transfer, Teller deposit/withdrawal và Corporate transfer approval.
- Provider-neutral interbank boundary.
- Internet Banking, Admin, Teller, Audit, Notification và Reporting.
- Schema-per-service, idempotency, owner-side authorization, audit và production readiness.

Loan nằm ngoài MVP.

## Trạng thái tổng thể

**PARTIALLY IMPLEMENTED** — Phase 7's bounded implementation is present in repository source and feature evidence. Phase 8 release readiness is in progress; production decisions and live E2E remain OPEN/UNVERIFIED. This roadmap review did not run tests or verify a live environment.

## Các phase

| Phase | Objective | Status | Dependency / evidence |
|---|---|---|---|
| 0 | Chốt contract, mô hình và MVP decisions | Complete for baseline; open decisions remain | Architecture, API, event, ERD và business rules |
| 1 | Technical foundation | Complete | Service template, schema isolation, Flyway, CI and observability foundation |
| 2 | Identity, Party, Corporate and Branch | Complete — bounded first slice | 12 Identity + 3 Party + 4 Branch + 21 Corporate tests in previous workspace evidence |
| 3 | Account and Ledger | Complete — bounded first slice | Account/Ledger services, 3 Account + 4 Ledger tests |
| 4 | Retail internal transfer and Teller | Complete — bounded first slice | Retail transfer and Ledger execution, 12 Transfer tests |
| 5 | Corporate approval and transfer enforcement | Complete — bounded first slice | Corporate approval and approval-enforced Transfer implementation |
| 6 | Interbank transfer | Complete — provider-neutral sandbox | 70-test smoke evidence + mock provider; real provider remains deferred |
| 7 | Channels, Audit, Notification and Reporting | IMPLEMENTED — bounded first slice | Current feature evidence is in [Channels and Operations](docs/specifications/features/channels-operations.md) and the [January plan](docs/plans/active/plan-jan-2027-01.md); live E2E is not implied |
| 8 | Production readiness | PARTIALLY IMPLEMENTED | Operational procedures and local release-readiness work exist; owner decisions, live E2E and production rehearsal evidence remain OPEN/UNVERIFIED |
| Later | Loan | Deferred | Out of MVP |

## Phases 0-2

### Phase 0

- Objective: Establish accepted architecture and MVP boundaries.
- Acceptance: Contracts and decisions are consistent and blockers are recorded.
- Evidence: ADRs, architecture, API, event, ERD and business rules.

### Phase 1

- Objective: Service foundation and schema-per-service.
- Acceptance: Service template builds/tests, migration ownership and CI are verified.
- Historical evidence reference: `docs/plan/phase/Phase-1-Technical-Foundation.md` (UNVERIFIED; the referenced file is absent from this repository).

### Phase 2

- Objective: Identity, Party/Customer, Corporate and Branch first slice.
- Acceptance: Owner-side authorization, logical references and audit tests pass.
- Historical evidence reference: `docs/plan/phase/Phase-2-Identity-Party-Corporate-Branch.md` (UNVERIFIED; the referenced file is absent from this repository).

## Phases 3-6

### Phase 3

- Objective: Account lifecycle and Ledger double-entry.
- Acceptance: Debit/Credit balance, immutable posting and reversal.
- Historical plan reference: `docs/plan/phase/Phase-3-Account-Ledger.md` (UNVERIFIED; absent from this repository). Ledger/Account test files remain in source; no tests were rerun for this roadmap review.

### Phase 4

- Objective: Retail internal transfer and Teller.
- Acceptance: Idempotent transfer, Ledger posting and timeout as processing/unresolved.
- Historical plan reference: `docs/plan/phase/Phase-4-Retail-Internal-Transfer.md` (UNVERIFIED; absent from this repository). Transfer test files remain in source; no tests were rerun for this roadmap review.

### Phase 5

- Objective: Corporate approval and approval-enforced Transfer.
- Acceptance: Maker-Checker, immutable policy version, append-only history and no execution before approval.
- Evidence: Corporate approval feature implementation is recorded in source and the [Corporate Approval specification](docs/specifications/features/corporate-approval.md).
- Historical plan reference: `docs/plan/phase/corporate-approval/plan.md` (UNVERIFIED; absent from this repository).

### Phase 6

- Objective: Provider-neutral interbank boundary.
- Acceptance: Submission idempotency, unresolved timeout, outcome deduplication and no Ledger/settlement side effects.
- Historical smoke-verdict reference: `docs/plan/phase/interbank-transfer/checkpoints/SMOKE_TEST_VERDICT.md` (UNVERIFIED; absent from this repository).
- Historical scope reference: `docs/plan/phase/Phase-6-Interbank-Transfer.md` (UNVERIFIED; absent from this repository). Current requirements remain in the [Interbank Transfer specification](docs/specifications/transfer/interbank-transfer.md).

## Phase 7

### Objective

Complete channel-aware operations and provider-neutral Audit, Notification and Reporting behavior.

### Scope

- Internet Banking, Admin and Teller authorization.
- Service-owner resource, organization, account and branch scope.
- Durable and deduplicated Audit records.
- Provider-neutral Notification requests and delivery attempts.
- Scoped Reporting projections and bounded exports.

### Dependencies

- Phase 2-6 bounded slices.
- API Gateway technology remains OPEN.
- Event broker remains OPEN.
- Notification provider remains OPEN.

### Acceptance

- No cross-resource/channel/branch access.
- Duplicate audit and notification commands have no duplicate side effects.
- Reporting never becomes a balance or Ledger authority.
- Workspace verification remains green.

### Current evidence

- Phase 7 spec: [Channels and Operations](docs/specifications/features/channels-operations.md).
- Current implementation/backlog evidence: [January plan](docs/plans/active/plan-jan-2027-01.md).
- Historical Phase 7 plan reference: `docs/plan/phase/channels-operations/plan.md` (UNVERIFIED; absent from this repository).
- The API Documentation implementation record is archived at [API Documentation Implementation Report](docs/reports/archive/API-DOCUMENTATION-IMPLEMENTATION-REPORT-2026-11-22.md).
- Test totals in older status snapshots differ; no full workspace suite was run during this roadmap review.

## Phase 8

- Objective: Production release readiness.
- Acceptance: Security review, load/concurrency tests, HA/DR, monitoring, backup/restore, deployment and rollback.
- Status: PARTIALLY IMPLEMENTED; production approval and live E2E remain open.
- Spec: [Production Readiness](docs/specifications/features/production-readiness.md).
- Historical plan reference: `docs/plan/phase/production-readiness/plan.md` (UNVERIFIED; absent from this repository).

## Critical dependencies and open decisions

| Decision | Status | Blocks |
|---|---|---|
| External interbank network/provider/protocol | OPEN | Real Phase 6 integration |
| Interbank settlement/reversal/reconciliation | OPEN | Financial production behavior |
| API Gateway | OPEN | Public channel routing |
| Event broker | OPEN | Notification/Audit/Reporting event transport |
| Transaction limits and business-day rules | OPEN | Production validation policy |
| Production Kubernetes provider/topology | OPEN | Production deployment |
| Production external secret store/workload identity | OPEN | Production secrets |

## Source-of-truth rules

- `CURRENT_STATUS.md`: current execution state and next action.
- `PROJECT_ROADMAP.md`: phase-level objectives, dependencies and milestones.
- `docs/decisions/`: accepted architectural decisions and historical rationale.
- `docs/architecture/`: architecture and contract references.
- `docs/specifications/`: domain, API, identity, account, transfer, teller and feature specifications.
- `docs/plans/active/` and `docs/plans/archive/`: current and superseded implementation plans.

Some historical `docs/plan/phase/` references are absent from the repository and are marked UNVERIFIED above; no replacement documents are inferred. Current status is summarized in [CURRENT_STATUS.md](./CURRENT_STATUS.md).
