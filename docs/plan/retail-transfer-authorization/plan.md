# Implementation Plan: Retail Internal Transfer Authorization and Eligibility

**Date**: 2026-12-12
**Spec**: no dedicated retail-transfer feature spec; requirements normalized from `docs/plan/phase/Phase-3-Account-Ledger.md`, `docs/plan/phase/Phase-4-Retail-Internal-Transfer.md`, `docs/domain/BUSINESS-RULES.md`, `docs/api/API-CONTRACTS.md`, ADR-012, ADR-013 and ADR-014
**Research**: [research.md](./research.md)

## Summary

Implement the missing P0 safeguards for retail internal transfer in three independently verifiable slices:

1. Add an owner-safe internal Account eligibility contract.
2. Make Ledger reject insufficient funds and concurrent double spending while posting atomically.
3. Make Transfer preflight accounts, preserve idempotency/ambiguity semantics and expose an owner-safe reconcile/read flow.

This plan does not implement Corporate transfer execution, external interbank payment, fees, limits, overdrafts or the API Gateway.

## Technical Context

- **Language/Version:** Java 21, Spring Boot 3
- **Dependencies:** Spring Web, Spring Security Resource Server, Spring JDBC, PostgreSQL 17.12, Flyway
- **Storage:** `account_schema`, `ledger_schema`, `transfer_schema`; no cross-schema SQL or foreign keys
- **Internal protocol:** REST
- **Money:** `BigDecimal` in Java and `NUMERIC` in PostgreSQL, VND only
- **Authorization:** Keycloak access token validation plus resource-owner checks; Identity lookup where an effective grant is approved
- **Testing:** JUnit 5, Mockito, Testcontainers or existing PostgreSQL integration harness
- **Ambiguous outcomes:** timeout remains `PROCESSING`; only a verified Ledger operation-key result may become `SETTLED`

## Constitution Check

The repository has no standalone `constitution.md`. The following approved constraints are treated as the project constitution:

- PASS: each service owns and writes only its schema.
- PASS: no cross-schema foreign key or direct cross-service table access.
- PASS: Ledger is the only authoritative balance/posted-journal source.
- PASS: all financial amounts use exact decimal types.
- PASS: idempotency is scoped by actor, operation and business scope.
- PASS: posted Ledger entries are immutable and corrected through reversal.
- PASS: account and transfer resources enforce authorization at the owner service.
- PASS: unknown outcomes are not converted into confirmed failure.
- WARN: Identity-authoritative transfer authorization depends on publishing the transfer permission and machine audiences; ADR-013 intentionally left financial commands outside its initial account-read scope.

## Applied Guidelines

- No migration/transformation guideline applies; this is a brownfield capability extension in Java/Spring.
- **Guideline inputs reviewed:** ADR-012 internal REST boundaries, ADR-013 resource-owner authorization, ADR-014 scoped effective grants, clean-architecture layout and existing service test patterns.

## Implementation Steps

### Step 1: Cross-cutting normalized requirements
- **Requirements:** REQ-RT-001 through REQ-RT-010
- **Design inputs:** `docs/plan/phase/Phase-3-Account-Ledger.md`, `docs/plan/phase/Phase-4-Retail-Internal-Transfer.md`, `docs/domain/BUSINESS-RULES.md`
- **Description:** Normalize the accepted transfer constraints into executable requirements and require owner review of the two blocking proposed defaults: `transfer:submit`/`SELF` grant and the no-overdraft MVP rule.

### Step 2: Account eligibility contract
- **Requirements:** REQ-RT-001, REQ-RT-002, REQ-RT-007, REQ-RT-010
- **Design inputs:** [AccountController.java](/home/phudev/Developer/projects/Core-Banking-System/services/account-service/src/main/java/com/banking/platform/account/web/AccountController.java), [AccountService.java](/home/phudev/Developer/projects/Core-Banking-System/services/account-service/src/main/java/com/banking/platform/account/application/AccountService.java), [AccountRepository.java](/home/phudev/Developer/projects/Core-Banking-System/services/account-service/src/main/java/com/banking/platform/account/application/port/out/AccountRepository.java)
- **Description:** Add a private machine-to-machine Account eligibility endpoint returning account ID, party ID, account type, currency and ACTIVE/BLOCKED/CLOSED status. It must validate caller audience and role, return 404/403 without leaking cross-party data and use no direct cross-service database access.

### Step 3: Ledger sufficiency and posting
- **Requirements:** REQ-RT-003, REQ-RT-004, REQ-RT-007, REQ-RT-010
- **Design inputs:** [LedgerService.java](/home/phudev/Developer/projects/Core-Banking-System/services/ledger-service/src/main/java/com/banking/platform/ledger/application/LedgerService.java), [JdbcLedgerRepository.java](/home/phudev/Developer/projects/Core-Banking-System/services/ledger-service/src/main/java/com/banking/platform/ledger/persistence/JdbcLedgerRepository.java)
- **Description:** Extend journal posting to atomically validate debit sufficiency under a concurrency-safe Ledger transaction. Repeated operation keys must replay the same committed journal. Insufficient funds must return a typed `422`/business conflict and must create no journal, entry or audit success record.

### Step 4: Operation-key reconciliation
- **Requirements:** REQ-RT-003, REQ-RT-006, REQ-RT-008
- **Design inputs:** [LedgerController.java](/home/phudev/Developer/projects/Core-Banking-System/services/ledger-service/src/main/java/com/banking/platform/ledger/web/LedgerController.java), [JdbcLedgerRepository.java](/home/phudev/Developer/projects/Core-Banking-System/services/ledger-service/src/main/java/com/banking/platform/ledger/persistence/JdbcLedgerRepository.java)
- **Description:** Add an internal lookup by immutable operation key and restrict it to a service identity. Return the posted journal if it exists; otherwise return a not-found/unknown outcome distinct from confirmed failure.

### Step 5: Transfer submit preflight
- **Requirements:** REQ-RT-001, REQ-RT-002, REQ-RT-005, REQ-RT-007, REQ-RT-008
- **Design inputs:** [RetailTransferService.java](/home/phudev/Developer/projects/Core-Banking-System/services/transfer-service/src/main/java/com/banking/platform/transfer/application/RetailTransferService.java), [ChannelAuthorizationService.java](/home/phudev/Developer/projects/Core-Banking-System/services/transfer-service/src/main/java/com/banking/platform/transfer/application/ChannelAuthorizationService.java), [HttpLedgerExecutionClient.java](/home/phudev/Developer/projects/Core-Banking-System/services/transfer-service/src/main/java/com/banking/platform/transfer/integration/HttpLedgerExecutionClient.java)
- **Description:** Before creating or posting a transfer, resolve the caller's Identity/Party and source/destination eligibility through owner APIs. Reject mismatched party, inactive account, invalid currency/amount/account pair and missing branch scope. Preserve existing idempotency conflict/replay behavior.

### Step 6: Transfer read and reconcile ownership
- **Requirements:** REQ-RT-009, REQ-RT-006, REQ-RT-008
- **Design inputs:** [TransferController.java](/home/phudev/Developer/projects/Core-Banking-System/services/transfer-service/src/main/java/com/banking/platform/transfer/web/TransferController.java), [RetailTransferService.java](/home/phudev/Developer/projects/Core-Banking-System/services/transfer-service/src/main/java/com/banking/platform/transfer/application/RetailTransferService.java)
- **Description:** Require authenticated owner authorization for retail transfer reads and reconciliation. On reconcile, query Ledger by operation key and only then transition `PROCESSING` to `SETTLED`; keep timeout/unknown outcomes unresolved until verified.

### Step 7: Integration and concurrency verification
- **Requirements:** REQ-RT-001 through REQ-RT-010
- **Design inputs:** existing Account/Ledger/Transfer unit and integration tests
- **Description:** Add focused unit and Testcontainers/PostgreSQL tests for owner mismatch, account status, insufficient funds, concurrent debit, idempotent retry, ledger timeout and operation-key reconciliation.

### Step 8: Contract and status documentation
- **Requirements:** REQ-RT-006, REQ-RT-008, REQ-RT-009
- **Design inputs:** `docs/api/API-CONTRACTS.md`, `docs/architecture/CURRENT_SYSTEM_GUIDE.vi.md`, `docs/architecture/EVENT-CONTRACTS.md`
- **Description:** Update API contracts and current-system status only after implementation evidence exists. Do not mark production-ready or add broker/event claims.

## Project Structure

```text
services/account-service/src/main/java/com/banking/platform/account/
  web/AccountController.java
  application/AccountAuthorizationService.java
  application/AccountService.java
  application/port/out/AccountRepository.java
  persistence/JdbcAccountRepository.java

services/ledger-service/src/main/java/com/banking/platform/ledger/
  web/LedgerController.java
  application/LedgerService.java
  application/port/out/LedgerRepository.java
  persistence/JdbcLedgerRepository.java

services/transfer-service/src/main/java/com/banking/platform/transfer/
  web/TransferController.java
  application/RetailTransferService.java
  application/ChannelAuthorizationService.java
  integration/HttpLedgerExecutionClient.java
  application/port/out/RetailTransferRepository.java
  persistence/JdbcRetailTransferRepository.java
```

## Testing Strategy

- **appType:** API-only with PostgreSQL persistence
- **Critical journeys:**
  1. Owned ACTIVE accounts can complete an internal VND transfer.
  2. Source/destination account mismatch or blocked account is denied.
  3. Insufficient source balance is denied with no journal.
  4. Concurrent debits cannot double-spend.
  5. Same idempotency key and payload replay is safe; changed payload conflicts.
  6. Ledger timeout remains PROCESSING and reconcile becomes SETTLED only after operation-key lookup finds a journal.
- **Primary validation stack:** JUnit 5 + Mockito + PostgreSQL Testcontainers
- **Fallback matrix:**
  - `infra-tier`: Testcontainers PostgreSQL → existing local PostgreSQL/Docker Compose. Docker unavailable is a known gate.
  - `browser-tier`: not primary for this backend feature.
- **Environment requirements:** Docker or a local PostgreSQL 17.12 instance, Java 21, Maven Wrapper
- **Known gaps:** if Docker is unavailable, concurrency and transaction behavior require a local PostgreSQL fallback; unit tests alone are insufficient.
- **Test data strategy:** UUID-isolated accounts/transfers, no shared fixed financial balance, clean schema/test transaction per test.
- **Acceptance criteria:** all P0 scenarios pass; no duplicate journal/transfer; no negative source balance under concurrent posting; timeout is never exposed as confirmed failure.

## Task Breakdown

### Phase 1 — Setup and contracts
- [x] T001 [Plan:1.1] Capture and owner-review the normalized `REQ-RT-*` requirements in `docs/plan/retail-transfer-authorization/plan.md`.
- [x] T002 [Plan:2.1] Define the internal Account eligibility response and machine-role contract in `services/account-service/src/main/java/com/banking/platform/account/web/AccountController.java`.
- [x] T003 [P] [Plan:3.1] Define the Ledger operation-key lookup and insufficient-funds error contract in `services/ledger-service/src/main/java/com/banking/platform/ledger/web/LedgerController.java`.
- [x] T004 [P] [Plan:5.1] Define the reconciled transfer state contract in `services/transfer-service/src/main/java/com/banking/platform/transfer/domain/RetailTransferRecord.java` and `services/transfer-service/src/main/java/com/banking/platform/transfer/domain/TransferStatus.java`.

### Phase 2 — Account eligibility slice
- [x] T005 [Plan:2.1] Add an internal eligibility lookup method to `services/account-service/src/main/java/com/banking/platform/account/application/AccountService.java` and `services/account-service/src/main/java/com/banking/platform/account/application/port/out/AccountRepository.java`.
- [x] T006 [P] [Plan:2.1] Implement the Account eligibility JDBC lookup in `services/account-service/src/main/java/com/banking/platform/account/persistence/JdbcAccountRepository.java`.
- [x] T007 [Plan:2.1] Add a private endpoint for Account eligibility in `services/account-service/src/main/java/com/banking/platform/account/web/AccountController.java`.
- [x] T008 [Plan:2.1] Restrict the private endpoint to the dedicated Account audience/client role in `services/account-service/src/main/java/com/banking/platform/account/config/AccountSecurityConfiguration.java`.
- [x] T009 [P] [Plan:2.1] Add unit/integration tests for ACTIVE, BLOCKED, CLOSED, owned, cross-owner and unavailable-owner cases.

### Phase 3 — Ledger sufficiency and reconciliation
- [x] T010 [Plan:3.1,3.2] Add insufficient-funds validation and typed exception handling in `services/ledger-service/src/main/java/com/banking/platform/ledger/application/LedgerService.java`.
- [x] T011 [Plan:3.1] Add atomic source-balance serialization/check and operation-key replay in `services/ledger-service/src/main/java/com/banking/platform/ledger/persistence/JdbcLedgerRepository.java`.
- [x] T012 [P] [Plan:3.2] Add internal operation-key lookup in `services/ledger-service/src/main/java/com/banking/platform/ledger/web/LedgerController.java` and `services/ledger-service/src/main/java/com/banking/platform/ledger/application/LedgerService.java`.
- [x] T013 [P] [Plan:3.1] Add Testcontainers/concurrency tests for insufficient funds and two simultaneous debit posts in `services/ledger-service/src/test/java/com/banking/platform/ledger/persistence/`.
- [x] T014 [P] [Plan:3.2] Add replay and operation-key reconciliation tests in `services/ledger-service/src/test/java/com/banking/platform/ledger/application/` and `services/ledger-service/src/test/java/com/banking/platform/ledger/persistence/`.

### Phase 4 — Transfer preflight and reconciliation
- [x] T015 [Plan:5.1] Add an Account eligibility client to `services/transfer-service/src/main/java/com/banking/platform/transfer/integration/`.
- [x] T016 [Plan:5.1] Make `RetailTransferService.submit` call eligibility/owner validation before transfer creation and Ledger posting in `services/transfer-service/src/main/java/com/banking/platform/transfer/application/RetailTransferService.java`.
- [x] T017 [Plan:5.1] Extend `ChannelAuthorizationService` to migrate retail submit/read checks to approved Identity effective grants plus account/branch scope in `services/transfer-service/src/main/java/com/banking/platform/transfer/application/ChannelAuthorizationService.java`.
- [x] T018 [Plan:6.1] Add owner authorization and reconcile behavior to `services/transfer-service/src/main/java/com/banking/platform/transfer/web/TransferController.java` and `services/transfer-service/src/main/java/com/banking/platform/transfer/application/RetailTransferService.java`.
- [x] T019 [Plan:4.1] Add operation-key lookup support to `services/transfer-service/src/main/java/com/banking/platform/transfer/integration/HttpLedgerExecutionClient.java`.
- [x] T020 [Plan:5.1] Add Transfer unit coverage for owned, unowned, blocked, insufficient-funds and unavailable dependency paths in `services/transfer-service/src/test/java/com/banking/platform/transfer/application/RetailTransferServiceTests.java`.
- [x] T021 [P] [Plan:5.1,6.1] Add endpoint/resource authorization tests in `services/transfer-service/src/test/java/com/banking/platform/transfer/application/ChannelAuthorizationServiceTests.java` and `services/transfer-service/src/test/java/com/banking/platform/transfer/web/`.
- [x] T022 [P] [Plan:5.1] Add idempotency replay/conflict timeout tests in `services/transfer-service/src/test/java/com/banking/platform/transfer/application/RetailTransferServiceTests.java`.
- [x] T023 [Plan:6.1] Add reconciliation tests for `PROCESSING -> SETTLED` and for Ledger lookup unknown/not-found states in `services/transfer-service/src/test/java/com/banking/platform/transfer/application/RetailTransferServiceTests.java`.
- [x] T024 [Plan:7.1] Run full Transfer, Ledger and Account module verification plus PostgreSQL integration/concurrency tests.
- [x] T025 [Plan:8.1] Update `docs/api/API-CONTRACTS.md` and `docs/architecture/CURRENT_SYSTEM_GUIDE.vi.md` with the implemented contracts only.
- [x] T026 [Plan:8.1] Update `docs/architecture/EVENT-CONTRACTS.md` only if reconciliation or status events are actually implemented; otherwise record that event delivery remains OPEN.
- [x] T027 [Plan:7.1,8.1] Run the final requirement traceability review and record PASS/BLOCKED evidence in the plan checkpoint files.

## Complexity Tracking

| Violation or unresolved policy | Why Needed | Alternative Rejected |
|---|---|---|
| No overdraft policy is assumed | Prevent a source account from becoming negative in MVP | Allowing overdraft would require an approved credit/line-of-credit policy not present in the repository |
| Transfer must depend on Account and Ledger | Account owns lifecycle/party ownership; Ledger owns balance and journal atomicity | Direct cross-schema SQL would violate ADR-004 |
| Identity transfer grant remains proposed | Owner authorization is mandatory, but ADR-013 only accepted account reads | Reusing existing account claims as the financial authorization authority would leave financial commands outside the accepted migration |

## Requirement Mapping

| REQ ID | Description | Plan Items | Implementation Evidence |
|---|---|---|---|
| REQ-RT-001 | Authenticated caller may submit retail transfer only with approved scoped authorization | 1.1, 5.1 | `AccountAuthorizationService`, `ChannelAuthorizationService`, Identity effective grant resolution |
| REQ-RT-002 | Source/destination account owner, status and branch eligibility are validated by owner services | 2.1, 5.1 | `AccountController`, `AccountService`, `AccountRepository`, `ChannelAuthorizationService` |
| REQ-RT-003 | Source debit cannot reduce the posted Ledger balance below zero in MVP | 3.1, 4.1, 5.1 | `LedgerService`, `JdbcLedgerRepository`, `LedgerServiceTests`, `Ledger` integration tests |
| REQ-RT-004 | Internal posting uses a balanced, atomic double-entry journal | 3.1 | `LedgerService.validate`, `JdbcLedgerRepository.post` |
| REQ-RT-005 | Transfer and journal retries use operation-specific idempotency and conflict detection | 5.1 | `RetailTransferService`, `JdbcRetailTransferRepository`, Ledger operation key |
| REQ-RT-006 | Timeout is PROCESSING, while settled status requires verified operation-key reconciliation | 4.1, 6.1 | Ledger operation-key lookup, reconcile command, Transfer status updates |
| REQ-RT-007 | VND, positive amount, distinct accounts and valid account pair are enforced | 2.1, 3.1, 5.1 | `RetailTransferRequest` validation, Ledger validation, Account eligibility response |
| REQ-RT-008 | Sensitive submit/reconcile actions record actor, result and correlation ID | 5.1, 6.1 | Transfer/Ledger audit records and correlation ID handling |
| REQ-RT-009 | Retail transfer read/reconcile endpoints enforce owner or approved operator scope | 6.1 | `TransferController`, `ChannelAuthorizationService`, owner-scope tests |
| REQ-RT-010 | No cross-service direct table access or cross-schema FK is introduced | 2.1, 3.1 | REST Account/Ledger clients, service-owned repositories and schemas |
