# 02 — Codebase Clean-Layer Architecture Roadmap

**Status:** Approved roadmap implementation is complete and reactor-verified. Payment and Notification now use database-backed dispatch outboxes; ambiguous outcomes are held for reconciliation. A protected Notification operator-resolution workflow remains a separate follow-up.

**Goal:** Improve testability and keep framework, persistence, HTTP, and external-system details behind explicit service-owned boundaries. Preserve route/JSON shapes and authorization; use additive, service-owned migrations for the approved outbox work and return pending states before provider dispatch.

**Approach:** Pilot a narrow change, characterize behavior, then apply only the proven pattern. Do not reorganize every package or introduce a shared framework by default.

## 1. Current-state audit

### 1.1 Repository shape and technology

- The root Maven reactor contains 15 modules: 11 banking/domain services, the separate `identity-provisioner` workload, the `identity-provisioner-cli`, `service-template`, and `api-docs-service`.
- `docs/domain/BOUNDED_CONTEXTS.md` describes 12 contexts, some proposed. Those conceptual contexts are not evidence that every context has a deployable service. There is no separate transaction-service module in the current reactor.
- Java 21/Spring services use explicit SQL, `JdbcTemplate`, and Flyway migrations rather than JPA entity/repository infrastructure. Preserve this stack unless a separately approved decision demonstrates a need to change it.
- Service schemas and database roles are service-owned. Synchronous service calls use explicit integration adapters. There is no common runtime library dependency on `service-template`.
- `service-template` and `api-docs-service` intentionally have a smaller package set; neither should be forced into domain-service layers.

Evidence: root `pom.xml`, [CI workflow](../../.github/workflows/ci.yml), [Banking Architecture](../architecture/BANKING_ARCHITECTURE.md), [Bounded Contexts](../domain/BOUNDED_CONTEXTS.md), and the module POMs.

### 1.2 Layer and dependency observations

- Most services have recognizable `web`, `application`, `domain`, `persistence`, `integration`, and `config` packages. The starting structure is service-specific but generally understandable.
- Application classes commonly import repository interfaces or classes from their service's `persistence` package. That makes the dependency direction less explicit than an application-owned port with a persistence adapter. This is a gradual boundary improvement, not evidence that SQL/JDBC must be replaced.
- Two concrete framework-boundary candidates were verified:
  - `PartyService` uses `JdbcTemplate` directly for idempotency reservation/replay, JSON response storage, and expiration, while also orchestrating Party creation and audit.
  - `JdbcApproverEligibilityClient` is in Corporate's `application` package but directly queries Corporate tables with `JdbcTemplate`; its `ApproverEligibilityClient` interface is already separate.
- Identity's `IdentityPrincipalService` imports `JdbcIdentityMappingRepository` only to call `opaquePrincipalReference`; that application service should not depend on a concrete persistence adapter for a deterministic value operation.
- The `domain` packages contain records used as API/service data shapes (for example `AccountResponse`), while web request records are also used by application and persistence. Class names alone do not prove these are incorrect domain models; classify usage before moving any DTO.
- No class was identified as safe to merge or delete from the inspected evidence. No dead-code claim is made.

### 1.3 Cross-cutting behavior that must not be flattened

- `CorrelationIdFilter` exists in Branch, Corporate, Identity, Party, the service template, and Transfer. The implementations are not behavior-identical: the service template snapshots/restores selected MDC values, logs request/status/duration, and retains other MDC values; the Party filter shown in the audit clears the MDC map after the request. Reuse must preserve the owning service's established behavior or be explicitly approved.
- Account authorization intentionally has an Identity-backed `account:read SELF` path and transitional JWT-claim checks for create/manage. ADR-013 limits accepted Identity-backed authorization to customer account reads. Do not “clean up” this distinction by changing permissions during a structural refactor.
- Corporate Membership, Mandate, Maker/Checker, and approval policies remain Corporate-owned. Do not merge them into Identity or infer corporate authority from a global Role.
- Ledger repository methods own JDBC transaction boundaries for journal posting/reversal. Preserve atomic journal, entries, and audit behavior and verify rollback/replay before moving responsibilities.
- At the audit baseline, Payment and Notification invoked external adapters from transactional application methods. The approved `ARCH-33` work moved those calls to scheduled workers after durable dispatch intent is committed; ambiguous outcomes are held rather than automatically retried.
- Retail and Corporate transfer workflows use distinct orchestration and authorization paths. Do not merge them based on naming similarity.
- The inspected CI workflow runs Maven verification but has no frontend npm test/lint/build job. Add frontend CI coverage only if separately in scope and approved; it is not a prerequisite to a Java package move.

### 1.4 Current package map and proposed direction

The target is incremental: add only `application/port/out` where a service needs a formal outgoing boundary, and keep the existing packages otherwise. `web`, `domain`, `persistence`, `integration`, and `config` stay service-local. `service-template`, API docs, and the small CLI are not forced into the full domain-service tree.

| Module | Current main packages | Proposed package tree / responsibility | Specific move, merge, or delete decision |
|---|---|---|---|
| `identity-service` | `config`, `web`, `application`, `domain`, `persistence` | Keep current tree; add `application/port/out` for Identity mapping/directory ports; `persistence` contains JDBC adapters only | Move port interfaces out of persistence; move `opaquePrincipalReference` out of JDBC adapter. No merge/delete. |
| `identity-provisioner` | `config`, `web`, `application`, `domain`, `persistence` | Keep as a separate workload with `application/port/out`; keep durable provisioning storage adapter local | Extract an application port from the current concrete `ProvisioningRepository`; do not merge into Identity runtime or CLI. No merge/delete. |
| `identity-provisioner-cli` | `cli` | Keep the small `cli` package; retain distinct configuration, device authorization, API client, command parsing responsibilities | No package expansion or merge with the server. No delete. |
| `party-service` | `config`, `web`, `application`, `domain`, `persistence` | Keep tree; add `application/port/out`; persistence adapters own Party and idempotency SQL | Pilot: extract idempotency storage from `PartyService`; extract a port and rename the current concrete JDBC `PartyRepository` adapter. No merge/delete. |
| `branch-service` | `config`, `web`, `application`, `domain`, `persistence` | Keep tree; add `application/port/out`; persistence owns the Branch JDBC adapter | Extract an application-owned port from the current concrete `BranchRepository` adapter. Keep Branch authorization and its schema together. No merge/delete. |
| `corporate-service` | `config`, `web`, `application`, `domain`, `persistence`, `integration` | Keep tree; add `application/port/out`; JDBC membership/mandate adapters stay in persistence and HTTP identity/Party adapters stay in integration | Move `JdbcApproverEligibilityClient` to persistence and extract ports for the current concrete Organization, Membership, ApprovalPolicy, and Approval repositories. No merge/delete. |
| `account-service` | `config`, `web`, `application`, `domain`, `persistence`, `integration` | Keep tree; add `application/port/out`; Identity client stays in integration | Move the Account repository contract to application-owned port only after authorization/contract tests are established. No merge/delete. |
| `ledger-service` | `web`, `application`, `domain`, `persistence` | Keep current tree; add `application/port/out` for Ledger repository | Preserve adapter-owned JDBC transaction boundaries. No merge/delete. |
| `transfer-service` | `config`, `web`, `application`, `domain`, `persistence`, `integration` | Keep current tree; add `application/port/out`; Corporate, Ledger and Payment adapters remain integration concerns | Extract ports from the current concrete Transfer and RetailTransfer repositories without merging their workflows. No merge/delete. |
| `payment-service` | `config`, `web`, `application`, `domain`, `persistence`, `integration` | Keep current tree; add `application/port/out`; provider stays an integration adapter | Extract an application port from the current concrete Payment repository after replay/idempotency tests; external side-effect/transaction redesign is separate. No merge/delete. |
| `audit-service` | `config`, `web`, `application`, `domain`, `persistence` | Keep current tree; add `application/port/out` for storage | Preserve audit write/read and retention behavior. No merge/delete. |
| `notification-service` | `web`, `application`, `domain`, `persistence`, `integration` | Keep current tree; add `application/port/out`; delivery stays an integration adapter | Move persistence port after request/delivery/retry tests; analyze network/transaction boundary separately. No merge/delete. |
| `reporting-service` | `config`, `web`, `application`, `domain`, `persistence` | Keep current tree; add `application/port/out` for report reads/exports | Preserve report authorization, filters, limits, and export idempotency. No merge/delete. |
| `service-template` | `config`, `web` | Keep intentionally small; it is a template, not a shared runtime library | Do not move its correlation filter into every service. No merge/delete. |
| `api-docs-service` | `config`, `web` | Keep intentionally small proxy/documentation boundary | Do not invent application/domain packages. No merge/delete. |

For the domain-service rows, the desired dependency direction is:

```text
web -> application use cases -> application-owned outgoing ports <- persistence/integration adapters
                                      \-> domain
config wires adapters and use cases
```

This diagram is a target boundary, not a requirement to add empty packages or relocate every class.

## 2. Refactoring rules and scope boundaries

1. Preserve every public HTTP route, request/response field, error status/body, OIDC audience/authority, idempotency rule, transaction boundary, event/audit field, and database migration behavior.
2. Do not change authorization policy in this roadmap. Changes to Identity grant semantics, role publication, Corporate policy, or branch/employee authority belong to their approved policy workstreams.
3. Keep SQL and JDBC. Put direct JDBC in persistence adapters, not in application orchestration. Do not introduce JPA or a generic repository framework.
4. Put outgoing port interfaces with the application policy that consumes them. Keep Spring/JDBC/HTTP implementations in persistence or integration.
5. Do not create a shared module from `service-template` merely to eliminate similar files. First define the cross-service contract, compare behaviors, and prove that consumers can depend on a real library without creating deployment coupling.
6. Do not move a DTO solely because its name ends in `Request` or `Response`. Trace producers/consumers and wire compatibility, then move only with explicit mapping tests.
7. Do not merge, delete, or rename classes based on similarity or apparent non-use. Require usage/reference evidence and endpoint/workflow tests.
8. Keep refactors small enough to revert independently; no schema changes are expected for the package-boundary tasks.

## 3. Phased task plan

### Phase 0 — Characterize the boundaries

| Task | Depends on | Planned affected files / artifacts | Acceptance criteria |
|---|---|---|---|
| [x] `ARCH-01` Record module responsibilities and current contracts | None | This roadmap; module READMEs where present; `docs/architecture/BANKING_ARCHITECTURE.md` only if a factual correction is approved | Confirm module ownership, routes, dependencies, persistence schema, transactions, error contracts, and authorization seams. Do not claim proposed bounded contexts are already implemented. |
| [x] `ARCH-02` Establish boundary-test approach in one pilot | `ARCH-01` | `services/party-service/pom.xml`; Party test sources; optional test-only package-rule configuration | Verify whether an architecture-test dependency already exists. If not, add the smallest test-only mechanism that can fail on `application -> JdbcTemplate` and `application -> persistence adapter`; avoid production dependencies. Capture current Party endpoint/replay/error behavior before refactor. |

**Completed pilot evidence (2026-11-30):** Added a test-only source boundary check without adding a dependency. `PartyService` now depends on application-owned ports; JDBC repository and idempotency SQL live in persistence adapters. `CreatePartyCommand`/`UpdatePartyCommand` keep the persistence boundary independent of web request records. `./mvnw -f services/party-service/pom.xml verify` passed: 5 tests, 0 failures/errors/skips, including 4 PostgreSQL-backed endpoint tests and the new architecture test. No migration or public API change was made.

### Phase 1 — Pilot in Party Service

| Task | Depends on | Planned affected files | Acceptance criteria and tests |
|---|---|---|---|
| [x] `ARCH-10` Move Party persistence contract behind an application-owned port | `ARCH-02` | `party/application/PartyService.java`; application commands and ports; current concrete `party/persistence/PartyRepository.java` (rename as a JDBC adapter); Party unit/integration tests | Application use cases depend on an application-owned port, not a persistence package/class; the persistence adapter no longer depends on web request records. The renamed adapter is the only owner of Party SQL. Existing API JSON, create/update/read, optimistic version, audit, and transaction behavior is unchanged. |
| [x] `ARCH-11` Extract Party idempotency storage from application orchestration | `ARCH-10` | `PartyService.java`; new `application/port/out` idempotency contract; new/updated `persistence` JDBC adapter; Party endpoint tests | `PartyService` no longer issues SQL. Same-key/same-payload replay, same-key/different-payload conflict, in-progress conflict, expiry behavior, response serialization, audit, and atomic transaction outcome remain covered. Do not alter the schema or retention duration. |
| [x] `ARCH-12` Validate Party pilot and document the pattern | `ARCH-10`, `ARCH-11` | Party source/tests; this roadmap only if the pattern changes | `./mvnw -f services/party-service/pom.xml verify` passes. Boundary test fails if application imports JDBC or concrete persistence classes. Review the diff for HTTP/DB/API changes; none are allowed. |

### Phase 2 — Apply the proven boundary to service-owned adapters

| Task | Depends on | Planned affected files | Acceptance criteria and tests |
|---|---|---|---|
| [x] `ARCH-20` Move Corporate JDBC eligibility adapter to persistence | `ARCH-12` | `corporate/application/ApproverEligibilityClient.java`; `corporate/application/JdbcApproverEligibilityClient.java`; Corporate persistence package and tests | Application port remains the dependency of approval logic; JDBC implementation is registered in persistence and queries the same active `user_id` Membership/Mandate semantics. Verify Maker/Checker and inactive Membership/Mandate behavior with `./mvnw -f services/corporate-service/pom.xml verify`. |
| [x] `ARCH-28` Move remaining Corporate repository boundaries | `ARCH-20` | Corporate Organization, Membership, ApprovalPolicy, and Approval repository classes; application services; tests | Extract application-owned ports from concrete JDBC repositories and keep their implementations in persistence. Preserve Corporate ownership, query/transaction semantics, authorization, idempotency, and Maker/Checker behavior. Verify `./mvnw -f services/corporate-service/pom.xml verify`. |
| [x] `ARCH-21` Remove Identity application dependency on a JDBC implementation | `ARCH-12` | `identity/application/IdentityPrincipalService.java`; `identity/persistence/JdbcIdentityMappingRepository.java`; Identity tests | Move `opaquePrincipalReference` to a non-adapter utility owned by application/domain, preserving the exact opaque reference and audit output. Application depends only on a port. Verify `./mvnw -f services/identity-service/pom.xml verify`. |
| [x] `ARCH-22` Move Identity repository contracts to application ports | `ARCH-21` | Identity mapping and user-directory repository interfaces; application services; JDBC adapters; tests | Application code imports no Identity persistence type. API response, allowlist filtering, resolver audit, fail-closed behavior, and query semantics are unchanged. Verify Identity integration tests and package rules. |
| [x] `ARCH-23` Move Account and Branch repository contracts to application ports | `ARCH-12` | Account and Branch `application`, `persistence`, and tests | Move the existing Account interface and extract a port from the concrete Branch repository; keep JDBC adapters in persistence. Do not change the Account API mismatch, authorization model, or Branch claim behavior in this refactor. Verify `./mvnw -f services/account-service/pom.xml verify` and `./mvnw -f services/branch-service/pom.xml verify`. |
| [x] `ARCH-24` Move Ledger repository contract to an application port | `ARCH-12` | Ledger `application`, `persistence`, and tests | Preserve journal atomicity, balanced entries, idempotent post, reversal conflict, audit insertion, and rollback. Verify `./mvnw -f services/ledger-service/pom.xml verify`. |
| [x] `ARCH-25` Move Audit, Notification, and Reporting repository contracts | `ARCH-12` | Audit, Notification, and Reporting `application`, `persistence`, and tests | Storage contracts move without changing audit dedupe/search, notification states/attempts, report filters/page limits/export replay, or authorization behavior. Verify each module's `pom.xml verify`. |
| [x] `ARCH-26` Move Transfer and Payment repository contracts | `ARCH-12` | Transfer and Payment `application`, `persistence`, and tests | Extract application ports from the current concrete repositories; preserve distinct retail/corporate orchestration, idempotency record semantics, provider outcomes, and transfer execution behavior. Do not refactor cross-system side effects in the same patch. Verify both module suites. |
| [x] `ARCH-27` Move Identity Provisioner repository contract | `ARCH-12` | Provisioner `application`, `persistence`, and PostgreSQL integration tests | Extract an application port from the current concrete `ProvisioningRepository`. Provisioning remains a separate workload with the same dual approval, same-actor restrictions, audit, idempotency, least-privilege database grants, and supported action/scope set. Verify `./mvnw -f services/identity-provisioner/pom.xml verify`. |

Each task is independently reviewable; module changes may be scheduled in any order after `ARCH-12`, but a task must not be bundled with an authorization or schema change.

**Completed Phase 2 evidence (2026-11-30):** `ARCH-20` moved the Corporate JDBC eligibility component to `persistence` without changing its query; `./mvnw -f services/corporate-service/pom.xml verify` passed (22 tests). `ARCH-21`/`ARCH-22` moved both Identity repository contracts to `application/port/out` and moved the unchanged opaque-reference hash into an application utility; the new package-boundary and known-hash tests passed with `./mvnw -f services/identity-service/pom.xml verify` (29 tests). No API, authorization, schema, or SQL behavior was intentionally changed.

**Completed service-boundary evidence (2026-11-30):** `ARCH-23` moved the Account repository contract and introduced a Branch application port with a JDBC adapter; Account (13 tests) and Branch (5 tests) `verify` passed, including new application-layer package-boundary checks. No Account API discrepancy, authorization model, Branch claim behavior, or persistence query was changed.

`ARCH-24` moved the Ledger repository contract to `application/port/out` without changing the JDBC implementation or transaction boundary; Ledger `verify` passed (6 tests), including endpoint, journal behavior, and application-boundary tests.

`ARCH-25` moved the Audit, Notification, and Reporting contracts to their application-owned ports while leaving JDBC behavior and external side effects unchanged. Their `verify` commands passed: Audit (4 tests), Notification (5), and Reporting (6).

`ARCH-26` extracted application-owned ports for Corporate transfer, retail transfer, and payment storage; idempotency records now belong to their ports. Both modules passed `verify`: Transfer (16 tests) and Payment (8 tests). Provider/network transaction sequencing and service orchestration were left unchanged.

`ARCH-27` extracted the provisioner storage contract and its returned records into `application/port/out`; the JDBC adapter retains the SQL and JSON mapping. Provisioner `verify` passed (9 tests), including the PostgreSQL-backed approval, idempotency, and assignment workflow tests plus the application-boundary check.

`ARCH-28` moved Corporate organization, membership, policy, and approval contracts to application ports and renamed their JDBC adapters. Approval policy levels are now passed as an application-owned command instead of a web request type. Corporate `verify` passed (23 tests), including Maker/Checker, membership/mandate, policy, and boundary coverage; no SQL, transaction, authorization, idempotency, or public API behavior was changed.

`ARCH-40` adds source-boundary tests to the completed modules, checking application sources for imports of JDBC APIs or persistence packages. The rule is implemented in the module test suites and uses no new dependency; service-template remains excluded because no adapter boundary was moved there.

`ARCH-41` passed before the separately approved `ARCH-33` work: `./mvnw -B -ntp clean verify` built all 16 reactor projects with 161 tests passing (0 failures, 0 errors, 0 skips). The Phase 2 boundary changes required no migrations.

### Phase 3 — Resolve cross-cutting candidates without premature extraction

| Task | Depends on | Planned affected files / artifacts | Acceptance criteria |
|---|---|---|---|
| [x] `ARCH-30` Characterize correlation-ID filter contracts | `ARCH-01` | Six existing `CorrelationIdFilter` implementations and their tests in Branch, Corporate, Identity, Party, service-template, and Transfer | Record header validation, missing/blank behavior, response header, MDC keys, restoration/cleanup, logging, error status, and service name for every module. Do not copy the template implementation or change behavior during characterization. |
| [x] `ARCH-31` Decide whether any correlation logic should be shared | `ARCH-30` | Decision record only; possible future dedicated library POM and affected module POMs only after approval | Share only behavior with an approved common contract and explicit dependency direction. If no safe common subset exists, retain local implementations. Do not make `service-template` a runtime library by accident. |
| [x] `ARCH-32` Audit transport records before any DTO relocation | `ARCH-01` | Account, Party, Corporate, Branch, Transfer, Payment, Ledger, Audit, Notification, Reporting, and Identity web/application/domain call sites | For each candidate, identify HTTP-only fields, domain invariants, serialization consumers, and tests. Move only a DTO whose boundary is demonstrably wrong; preserve OpenAPI and JSON shape. No blanket renaming. |
| [x] `ARCH-33` Design and implement the Payment/Notification external-side-effect boundary | `ARCH-01` | Payment and Notification application ports/workers, JDBC adapters, additive Flyway migrations, integration tests, and operations docs | Commit dispatch intent with the originating operation, invoke adapters outside DB transactions, persist outcomes atomically, and hold ambiguous outcomes for reconciliation without automatic resubmission. Preserve routes/JSON shape; pending status is returned before provider dispatch. |
| [x] `ARCH-34` Confirm merge/delete decisions using references | `ARCH-01` | Repository reference search and module tests; no source files unless an independently approved removal follows | Produce a symbol-to-caller inventory. Until a candidate has no required caller and its route/workflow is covered, retain it. Current audit identifies no justified merge/delete. |

#### Correlation filter characterization and decision

| Service | Header handling and response | MDC, cleanup, and observability |
|---|---|---|
| Branch | Validates `X-Correlation-Id` against `[A-Za-z0-9._-]{1,64}`; missing generates UUID; blank/malformed returns 400. Echoes response header. | Sets `correlationId` and `serviceName=branch-service`; removes those keys in `finally` (does not restore prior values); no filter logging. |
| Corporate | Same validation, missing/blank behavior, 400 response, and header echo as Branch. | Sets `correlationId`, `serviceName=corporate-service`, plus request attribute `correlationId`; removes the two MDC keys in `finally`; no filter logging. |
| Party | Same validation and 400 behavior. Missing generates UUID; blank is rejected before the subsequent blank fallback. Echoes response header. | Sets `correlationId` and `serviceName=party-service`; calls `MDC.clear()` after the chain, clearing unrelated caller MDC too; no filter logging. |
| Transfer | Does not validate the supplied value; missing or blank generates UUID. Echoes the response header and writes request attribute `transferCorrelationId`. | No MDC or filter logging. |
| Identity | Validates the same pattern; missing generates UUID; blank/malformed returns 400. Echoes the response header. | Sets correlation/service/method/path and completion status/duration. Logs request start/completion and downstream exceptions. Snapshots and restores the six owned MDC keys; malformed input logs a warning and restores prior state. |
| Service Template | Same validation, missing/blank behavior, 400 response, and header echo as Identity. | Same request/status/duration logging and selective snapshot/restore model; template service name is `service-template`. |

Existing focused filter tests are in Identity (2 tests) and Service Template (3 tests); endpoint suites additionally assert response-header propagation in Branch and Corporate. The filter implementations are not contract-equivalent: Transfer accepts malformed IDs, Party clears all MDC, Corporate publishes an extra request attribute, and Identity/Template add logging and restore prior MDC. **Decision:** retain all six implementations locally. A common helper would either flatten these observably different contracts or require an unapproved shared contract; `service-template` remains a starter, not a runtime library. No behavior changes were made.

#### Transport-record audit decision

| Candidate observation | Evidence and consequence |
|---|---|
| Account, Branch, Party, and Corporate application services import request records from their `web` packages. | Account uses `CreateAccountRequest`/`StateChangeRequest`; Branch uses `CreateBranchRequest`; Party uses `CreatePartyRequest`/`UpdatePartyRequest`; Corporate uses membership, mandate, organization, policy, and approval request records. Their controllers deserialize these records and existing endpoint/integration tests pin their JSON. This is a genuine inward framework-boundary dependency; future cleanup should map each web record to an application command at the controller seam, not move or rename the public JSON DTO. The Party persistence port already accepts application commands, though its service entry point still receives web request types. |
| Several other service request records are located in `domain`, including Ledger journal/reversal, Transfer submission, Payment submission/outcome, Notification, Audit, and Reporting requests. | They are passed from their endpoint/service boundary and used as operation data; moving them wholesale would not establish a cleaner domain model. No relocation is justified without separating HTTP validation/serialization from any actual domain invariant and checking OpenAPI plus endpoint tests. |
| Internal HTTP client request records are private to integration adapters; for example, Corporate approval and Payment submission client bodies. | These are correctly scoped to outbound wire serialization and should remain adapter-local. |

**Decision:** this task is an audit, not blanket DTO relocation. Preserve all public request shapes; defer extraction of application commands for the web-coupled Account, Branch, Party, and Corporate services as a separately reviewable follow-up. No DTO was relocated in this audit.

#### Payment/Notification boundary analysis and implementation

| Event | Payment submission | Notification delivery |
|---|---|---|
| Crash/rollback before external call | Payment, audit, idempotency, and `payment_submission_outbox` intent share one transaction. Rollback removes all of them. | `/deliver` and `notification_delivery_outbox` intent share one transaction. Rollback leaves no queued delivery. |
| Provider exception/timeout or worker lease expiry | Worker records `UNRESOLVED`, marks outbox `RECONCILIATION_REQUIRED`, and does not resubmit. Existing `/reconcile` queries the provider; verified terminal outcome resolves the outbox. | Worker records `UNRESOLVED` and `DELIVERY_OUTCOME_UNKNOWN`, holds outbox for review, and does not redeliver. GET and attempts expose the held state. There is intentionally no resolution endpoint because Notification currently has no API authorization contract; a protected operator workflow remains deferred. |
| Duplicate request after commit | Existing idempotency replay returns the prior payment. The payment ID/outbox primary key prevents a second dispatch intent. | Existing notification-key replay returns the prior notification; the outbox primary key makes repeated `/deliver` calls idempotent. |

Both workers claim one row with `FOR UPDATE SKIP LOCKED`, commit the lease, call the provider outside a transaction, and then persist the result/attempt and outbox state in a separate transaction. Defaults are a 1-second poll and 120-second lease; both are configurable. Lease expiry is treated as ambiguous, never as permission to resend. The chosen policy favors duplicate prevention over automatic recovery: a crash before the provider call can also leave an item held even if no external side effect occurred. These local dispatch outboxes are not a broker/event publisher and do not provide exactly-once external delivery.

Payment's additive migration is `V2__create_payment_submission_outbox.sql`; Notification's is `V3__create_notification_delivery_outbox.sql` (Notification already used V2 for processed event IDs). Neither database is reset. No secret, authorization policy, or public route/JSON schema was changed; response status remains the same shape but may now be `PENDING_SUBMISSION`/`REQUESTED` until the worker completes.

**Decision:** implement the approved outbox design for both services. Ambiguous results are held in `UNRESOLVED`; no automatic retry/replay is permitted. Notification operator resolution is intentionally not exposed until a protected authorization/audit contract is approved.

**`ARCH-33` verification:** Payment `verify` passed (15 tests), including atomic payment/idempotency/outbox rollback, duplicate-submit replay, lease-expiry hold, verified reconciliation, queued response, and dispatcher outcomes. Notification `verify` passed (9 tests), including durable enqueue/rollback, idempotent enqueue, lease-expiry hold, no requeue while unresolved, late worker result update, and dispatcher outcomes. Final `./mvnw -B -ntp clean verify` passed all 16 reactor projects: 171 tests, 0 failures, 0 errors, 0 skips.

#### Symbol-to-caller inventory and retention decisions

| Symbol or family inspected | Caller / runtime reference | Decision |
|---|---|---|
| `IdentityPrincipalService` → `JdbcIdentityMappingRepository.opaquePrincipalReference` | Single application call to the JDBC helper | The dependency was replaced with the application-owned `IdentityPrincipalReference` operation; known-value test preserves the hash. No other callers justify retaining the helper on the adapter. |
| Corporate `JdbcApproverEligibilityClient` | `ApprovalWorkflowService` consumes `ApproverEligibilityClient`; Spring injects the adapter | Retain the distinct adapter and port, now located in persistence/application respectively. No safe merge with repository adapters because its eligibility query is a separate application integration. |
| Party `JdbcPartyRepository` and `JdbcPartyIdempotencyStore` | `PartyService` consumes application-owned repository/idempotency ports; Spring wires the JDBC implementations | Retain two adapters because domain persistence and idempotency reservation/replay are separate contracts and have distinct callers. |
| Six service-local `CorrelationIdFilter` classes | Spring servlet filter/component registration and service-specific endpoint/filter tests | Retain each local filter: the contracts differ as recorded above; merging would change request/response behavior or require a new shared contract. |
| Service repository/JDBC adapter families moved in Phase 2 | Their application-owned ports are consumed by the corresponding application services; Spring selects persistence implementations | Retain service-local adapters and ports. Distinct schemas, authorization and transaction responsibilities are not interchangeable, and application-boundary tests reject direct adapter dependencies. |
| `identity-provisioner` workload and `identity-provisioner-cli` | Separate runtime entry points: operator API/workload versus CLI client | Retain both; they have different deployment and credential boundaries and are not duplicate implementations. |

No unreferenced route or workflow was identified for deletion, and no service merge is justified by these references. `ARCH-34` makes no additional code change. The Phase 2 package moves preserve public endpoints and workflow paths, verified by the module suites and full reactor run below.

### Phase 4 — Enforce and verify

| Task | Depends on | Planned affected files | Acceptance criteria and tests |
|---|---|---|---|
| [x] `ARCH-40` Expand the proven package-boundary rule to completed modules | `ARCH-12`, relevant `ARCH-20`–`ARCH-28` tasks | Test-only architecture rule and affected module POMs | Rule rejects application imports of `JdbcTemplate`, concrete persistence adapters, and persistence-owned ports; adapter and module boundaries remain explicit. No empty-package requirement. |
| [x] `ARCH-41` Run cross-module regression verification | All selected refactor tasks | No source change unless a test finds a regression | Every changed module's `verify` passes; then run `./mvnw -B -ntp clean verify`. Check API response/error compatibility, migration checksums, and `git diff --check`. |
| [x] `ARCH-42` Close documentation and implementation evidence | `ARCH-41` | Relevant service READMEs and architecture docs, only where factual content changed | Document package ownership and test commands; record tasks deliberately deferred and why. Do not update conceptual bounded contexts to imply unimplemented services exist. |

### Dependency outline

```text
ARCH-01 -> ARCH-02 -> ARCH-10 -> ARCH-11 -> ARCH-12
                                      ARCH-12 -> ARCH-20..ARCH-27 (independent module batches)
                                      ARCH-20 -> ARCH-28 (remaining Corporate repository ports)
ARCH-01 -> ARCH-30 -> ARCH-31
ARCH-01 -> ARCH-32
ARCH-01 -> ARCH-33
ARCH-01 -> ARCH-34
ARCH-12 + selected module batches -> ARCH-40 -> ARCH-41 -> ARCH-42
```

## 4. Per-service class disposition

| Service | Concrete boundary work | Merge/delete now |
|---|---|---|
| Identity | Mapping and user-directory contracts are in `application/port/out`; opaque principal reference hashing is application-owned | None |
| Identity Provisioner | Provisioning contract and result records are in `application/port/out`; `JdbcProvisioningRepository` owns SQL and JSON persistence | None; do not merge workload with Identity or CLI |
| Identity Provisioner CLI | Preserve CLI orchestration, Device Authorization, and HTTP adapter separation in the existing package | None |
| Party | `application/port/out` contracts and commands; `JdbcPartyRepository` and `JdbcPartyIdempotencyStore` own SQL | None |
| Branch | `application/port/out/BranchRepository`; `JdbcBranchRepository` owns SQL; provisional claim semantics untouched | None |
| Corporate | Organization, Membership, policy, and approval ports are in `application/port/out`; JDBC adapters and eligibility client are in `persistence` | None |
| Account | Repository contract is in `application/port/out`; Identity integration remains in `integration` | None |
| Ledger | Repository contract is in `application/port/out`; JDBC transaction boundary and journal/audit atomicity preserved | None |
| Transfer | Corporate and retail repository ports are in `application/port/out`; JDBC adapters are separate; workflows remain distinct | None |
| Payment | Repository and provider ports are in `application/port/out`; JDBC submission outbox is in persistence; scheduled worker calls provider outside the DB transaction | None |
| Audit | Repository contract is in `application/port/out`; search/write semantics preserved | None |
| Notification | Repository and delivery ports are in `application/port/out`; JDBC delivery outbox/attempt tracking is in persistence; scheduled worker calls adapter outside transactions | None |
| Reporting | Repository contract is in `application/port/out`; authorization, filters, and export semantics preserved | None |
| Service Template | Keep as an intentionally small starter module; do not promote it to a shared runtime library without `ARCH-31` | None |
| API Docs | Keep as a small documentation proxy with `config` and `web` only | None |

## 5. Definition of done

- Every structural change is source- and test-anchored, service-owned, and independently reviewable.
- Application logic no longer depends on JDBC APIs or concrete persistence adapters in modules that completed their boundary tasks.
- Persistence and integration adapters implement application-owned contracts; no service-to-service database coupling or cross-service shared schema is introduced.
- Public routes and JSON shapes are preserved. The separately approved `ARCH-33` task changes provider-dispatch timing/status semantics and adds service-owned outbox migrations; authorization and existing secrets remain unchanged.
- Correlation filters are either retained or shared only after their observable differences are specified and tested.
- No class is merged or deleted without caller/reference evidence and workflow coverage.
- Changed module tests and full Maven reactor verification pass; documentation reflects only implemented facts.
- No Identity policy, user-seeding, credential, Keycloak, or unrelated production behavior is changed by this architecture roadmap.

## 6. Explicit exclusions

- Only the approved, checked roadmap tasks are implemented; checked tasks include their verification evidence above. Notification's protected operator-resolution path for `UNRESOLVED` remains a follow-up pending an authorization/audit contract.
- No service consolidation, new ORM, cross-service schema, new route, authorization migration, role-policy change, account fixture, or Keycloak change is included. The only new schema is the approved, additive Payment/Notification dispatch outbox.
- No broad package renaming, shared-kernel extraction, frontend architecture change, or dead-code deletion is approved.
- The identity/account seed flow is owned by [Roadmap 01](./01-IDENTITY-ACCOUNT-SEEDING.md); this roadmap must not implement or duplicate its provisioning tasks.
