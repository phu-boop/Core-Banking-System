# Implementation Plan: Channels, Audit, Notification and Reporting

**Date**: 2026-11-22 | **Status**: Approved scoped extension in progress | **Spec**: [Feature spec](../../../specs/phase-7-channels-operations/feature-spec.md)

## Execution Sequence

1. **Authorization batch**: T004-T006. Complete first because it protects all channel-facing resources.
2. **Audit integration batch**: T009. Verify persistence and schema isolation before Notification/Reporting.
3. **Notification batch**: T010-T013. Implement after channel and Audit safety gates pass.
4. **Reporting batch**: T014-T017. Implement projections and exports only after scope rules are verified.
5. **Verification batch**: T018-T020. Run cross-service deduplication and workspace smoke verification.
6. **Developer documentation**: Centralized API Documentation is already implemented and verified in `docs/api-documentation/`; it is an independent developer-facing addition to Phase 7 scope.

## Summary

The completed Phase 7 foundation covers channel-aware authorization, durable audit records, provider-neutral notification delivery state and scoped reporting projections. An approved extension adds a Kafka TransferFailed event and an authenticated in-app inbox for the initiating user. Transfer owns terminal transfer outcome; Notification owns inbox and delivery state; neither Notification nor Reporting can change financial state. Production Kafka topology, external providers and retention remain deferred.

## Technical Context

**Language/Version**: Java 21
**Primary Dependencies**: Spring Boot 3.5, Spring Security OAuth2, Spring Kafka, JDBC/PostgreSQL, Flyway, Next.js
**Storage**: `audit_schema`, `notification_schema` and projection/read model owned by each reporting producer or Reporting service
**Testing**: JUnit, Spring Boot MockMvc, PostgreSQL Testcontainers
**Target Platform**: Independent Spring Boot services and existing internal REST services
**Performance Goals**: Scope-constrained reads, bounded report ranges and idempotent event commands
**Constraints**:

- In-service authorization is mandatory; no API Gateway-only authorization.
- Audit, Notification and Reporting do not change financial outcome.
- Reporting never becomes the authoritative balance or Ledger source.
- At-least-once delivery must be safe through event-id deduplication.
- TransferFailed publication uses a transactional outbox and only follows a confirmed terminal failure.
- The TransferFailed consumer uses at-least-once delivery, processed-event deduplication and a recipient-scoped in-app inbox.
- Kafka is approved for this event flow only; production topology and other event domains remain open.
- External email/SMS provider and gateway protocols remain excluded until separately approved.

## Constitution Check

No repository constitution file exists. The plan follows the accepted architecture.

| Principle | Result | Plan alignment |
|---|---|---|
| Bounded-context ownership | PASS | Channel authorization stays in owning services; Audit/Notification/Reporting own their records |
| Schema isolation | PASS | Separate service schemas and no cross-service direct SQL access |
| Least privilege | PASS | Channel plus organization/account/branch/resource scope |
| Auditability | PASS | Durable record and deduplication identity |
| Financial correctness | PASS | Reports and notifications cannot post, reverse or alter financial state |
| Idempotency | PASS | Stable command/event identities and replayed read behavior |

## Applied Guidelines

- ADR-003 multi-channel scope.
- ADR-009 branch scope.
- ADR-012 REST and OAuth2 first-slice conventions.
- Existing API and event contract conventions.
- Transactional Outbox and consumer idempotency design from the event contracts.

## Implementation Steps

### Step 1: Scaffold channel and audit boundaries

- **Requirements**: REQ-001, REQ-004, REQ-006, REQ-007, REQ-008
- **Description**: Define a provider-neutral channel context, Audit submission/retrieval APIs and audit persistence with stable deduplication IDs.
- **Tasks**:
  - [x] T001 [Plan:1.1] Create the Phase 7 design skeleton in `docs/specs/phase-7-channels-operations/` and `docs/plan/phase/channels-operations/`.
  - [x] T002 [Plan:1.1] Add channel context and audit contracts to `docs/api/API-CONTRACTS.md`.
  - [x] T003 [Plan:1.1] Scaffold `services/audit-service/pom.xml`, application configuration and migrations for `audit_schema`.

### Step 2: Implement channel-aware authorization

- **Requirements**: REQ-001, REQ-002, REQ-003, REQ-004, REQ-005
- **Description**: Add reusable server-side channel/resource scope checks and apply them to Account, Transfer, Corporate and existing Admin/Teller routes.
- **Tasks**:
  - [x] T004 [Plan:2.1] Add channel and scope types under `services/*/src/main/java/com/banking/platform/*/application/`.
  - [x] T005 [Plan:2.1] Enforce Internet Banking account ownership in Account and Transfer endpoints.
  - [x] T006 [Plan:2.1] Enforce Teller branch scope and explicit Admin permission on existing management endpoints.

### Step 3: Implement durable Audit

- **Requirements**: REQ-006, REQ-007, REQ-008
- **Description**: Implement Audit record ingestion, deduplication, redaction and scoped audit reads without gateway-only trust.
- **Tasks**:
  - [x] T007 [Plan:3.1] Implement Audit domain types and JDBC repositories under `services/audit-service/src/main/java/com/banking/platform/audit/`.
  - [x] T008 [Plan:3.1] Implement `POST /internal/audit/records` and `GET /v1/audit/records` in `services/audit-service/src/main/java/com/banking/platform/audit/web/`.
  - [x] T009 [Plan:3.1] Add unit and PostgreSQL Testcontainers tests under `services/audit-service/src/test/java/com/banking/platform/audit/`.

### Step 4: Implement provider-neutral Notification

- **Requirements**: REQ-009, REQ-010, REQ-015
- **Description**: Add durable notification requests and delivery attempts with mock delivery and no financial side effects.
- **Tasks**:
  - [x] T010 [Plan:4.1] Scaffold `services/notification-service/` with `notification_schema`.
  - [x] T011 [Plan:4.1] Implement Notification and NotificationAttempt persistence under `services/notification-service/src/main/java/com/banking/platform/notification/`.
  - [x] T012 [Plan:4.1] Implement provider-neutral delivery boundary and mock provider adapter.
  - [x] T013 [Plan:4.1] Add duplicate notification and non-financial-side-effect tests under `services/notification-service/src/test/java/`.

### Step 5: Implement scoped Reporting projections

- **Requirements**: REQ-011, REQ-012, REQ-013
- **Description**: Add bounded reporting queries and export jobs backed by projections with source watermarks.
- **Tasks**:
  - [x] T014 [Plan:5.1] Scaffold `services/reporting-service/` and reporting projection migrations.
  - [x] T015 [Plan:5.1] Implement allowlisted report queries and organization/account/branch/channel scope checks.
  - [x] T016 [Plan:5.1] Implement bounded export job deduplication and format validation.
  - [x] T017 [Plan:5.1] Add Reporting tests proving projection lag is visible and balances remain Ledger-authoritative.

### Step 6: Wire cross-service evidence and verify

- **Requirements**: REQ-006, REQ-014, REQ-015
- **Description**: Add provider-neutral event consumers/outbox behavior and run workspace verification.
- **Tasks**:
  - [x] T018 [Plan:6.1] Add stable event-id deduplication behavior to cross-service consumer boundaries.
  - [x] T019 [Plan:6.1] Add smoke coverage for the Internet Banking, Teller, Admin, Audit, Notification and Reporting journeys.
  - [x] T020 [Plan:6.1] Run `./mvnw verify` and record the Phase 7 smoke-test verdict.

### Step 7: Add approved TransferFailed Kafka inbox flow

- **Requirements**: REQ-016, REQ-017, REQ-018, REQ-019, REQ-020, REQ-021
- **Description**: Publish only confirmed retail transfer failures through a service-owned transactional outbox; consume idempotently into an authenticated in-app inbox for the initiating user. Ambiguous Ledger outcomes remain `PROCESSING`.
- **Tasks**:
  - [x] T021 [Plan:7.1] Persist the Identity user ID and a safe failure code; classify definitive Ledger rejection separately from timeout/5xx ambiguity.
  - [x] T022 [Plan:7.1] Add Transfer outbox migration, repository and Kafka polling publisher with durable retries.
  - [x] T023 [Plan:7.1] Add local KRaft Kafka Compose service, Transfer/Notification configuration and local-only consumer retry/DLQ policy.
  - [x] T024 [Plan:7.1] Add Notification TransferFailed consumer with processed-event and business-key deduplication in one database transaction.
  - [x] T025 [Plan:7.1] Add authenticated, recipient-scoped inbox list/read APIs and Notification security configuration.
  - [x] T026 [Plan:7.1] Add same-origin Next.js notification API proxy and inbox UI using REST refresh.
  - [x] T027 [Plan:7.1] Add focused unit, PostgreSQL and Kafka integration tests; document operations and production policy gaps.

## Project Structure

```text
docs/specs/phase-7-channels-operations/
docs/plan/phase/channels-operations/
services/audit-service/
services/notification-service/
services/reporting-service/
services/{account,corporate,transfer}/src/main/java/.../
frontend/src/app/notifications/
```

## Testing Strategy

- **appType**: Spring Boot services plus a bounded Next.js in-app inbox.
- **Critical user journeys**:
  1. Internet Banking user reads only owned resources.
  2. Teller operates only in assigned branch scope.
  3. Admin action requires explicit permission and produces audit evidence.
  4. Duplicate audit and notification commands are deduplicated.
  5. Reports expose only permitted projected rows and a source watermark.
  6. Only a confirmed terminal Transfer failure creates one inbox notification for its initiator.
- **primaryValidationStack**: Maven Wrapper, JUnit, Spring MockMvc, PostgreSQL Testcontainers, Kafka Testcontainers, Node test runner.
- **fallbackMatrix**:
  - `infra-tier`: PostgreSQL Testcontainers; no substitute for schema ownership and migration acceptance.
  - `browser-tier`: Inbox route and authenticated owner-scope behavior; browser E2E is optional if no browser harness is available.
- **Environment requirements**: Java 21 and Docker for Testcontainers.
- **knownGaps**: Production Kafka topology/ACLs, external provider, retention, API Gateway and production retry policy remain open.
- **Test data strategy**: UUID identities, synthetic actor/account/organization/branch data and isolated schemas.
- **Acceptance criteria**: Scope denial, one audit/notification side effect, non-authoritative reports and successful workspace verification.

## Deferred Decisions

- API Gateway technology.
- Production Kafka topology, credentials/ACL provisioning, topic retention and broker decisions for other event domains.
- External email/SMS provider, verified contact source and consent policy.
- Production notification retention and production retry/DLQ policy.
- Public routing/API Gateway; customer inbox remains behind the existing same-origin frontend boundary.

## Requirement Mapping

| REQ ID | Description | Plan Items | Implementation Evidence |
|--------|-------------|------------|------------------------|
| REQ-001 | Channel context for Internet Banking, Admin and Teller | P1.1, P2.1 | Channel types and channel-aware authorization tests |
| REQ-002 | Internet Banking account/organization ownership | P2.1 | Account and Transfer scope enforcement |
| REQ-003 | Teller branch and permission scope | P2.1 | Teller branch authorization tests |
| REQ-004 | Explicit Admin permission | P1.1, P2.1 | Admin authorization tests |
| REQ-005 | Owning-service authorization | P2.1 | Service-level scope guards |
| REQ-006 | Durable sensitive-operation audit | P1.1, P3.1, P6.1 | Audit persistence and tests |
| REQ-007 | Audit deduplication and redaction | P1.1, P3.1 | Audit repository and duplicate tests |
| REQ-008 | Scoped audit reads | P1.1, P3.1 | Audit read endpoint tests |
| REQ-009 | Durable deduplicated notifications | P4.1 | Notification persistence and replay tests |
| REQ-010 | Delivery attempt status without financial side effects | P4.1 | NotificationAttempt and non-financial tests |
| REQ-011 | Reporting is projection-only | P5.1 | Reporting projection and Ledger-authority tests |
| REQ-012 | Allowlisted scoped report filters | P5.1 | Report query validation and scope tests |
| REQ-013 | Bounded deduplicated exports | P5.1 | Export format/range and duplicate tests |
| REQ-014 | At-least-once consumer safety | P6.1 | Event-id deduplication tests |
| REQ-015 | Preserve undecided providers outside approved slice | P4.1, P6.1 | Mock notification/delivery adapters and scoped transport decision |
| REQ-016 | Emit only confirmed terminal TransferFailed events atomically | P7.1 | Transfer outcome and outbox transaction tests |
| REQ-017 | Deduplicate event and notification side effects atomically | P7.1 | Duplicate/replay consumer integration tests |
| REQ-018 | Restrict inbox reads and updates to caller | P7.1 | Cross-recipient authorization tests |
| REQ-019 | Notifications cannot change financial state | P7.1 | Cross-service outcome invariance tests |
| REQ-020 | Bounded local consumer retry and dead-letter handling | P7.1 | Retry/DLQ integration tests |
| REQ-021 | No automatic MVP notification deletion | P7.1 | Persistence and retention-policy checks |
