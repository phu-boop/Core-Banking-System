# 01 — Identity and Account Seeding Roadmap

**Status:** G-01/SEED-01, the initial Retail role/credential choices, and the bounded Account fixture contract are approved. Identity/Keycloak lifecycle, service authorization, local-run recovery/target guards, and implementation validation remain gated; no runtime data has been changed.

**Scope:** A safe, repeatable way to prepare synthetic local/test principals and their owner-service records so approved customer and staff workflows can be exercised end to end.

**Not authorized by this document:** Production seeding, database reset/truncation, Keycloak realm reset, secret changes, role publication, changing permission status, granting global access, or bypassing owner-service APIs with direct SQL.

## Recorded owner decisions

| Gate | Decision | Scope boundary |
|---|---|---|
| `G-01` / `SEED-01` (2026-12-01) | Approve exactly one initial synthetic Retail customer: `DEMO-CUST-001`, username `demo-customer-01`, email `demo-customer-01@example.test`. | At G-01 this only selected the persona; later approvals below separately authorize the Role Assignment, temporary credential, and Account fixture. Corporate, staff, CLI operator/approver, and directory-reader personas remain excluded. |
| `G-04` (2026-12-01) | Approve `RETAIL_CUSTOMER` v1 with `account:read SELF` for that customer's own Party, using the existing two-person Role Assignment flow. | No new permission, scope, or global access; require a distinct approver. |
| `G-03` (2026-12-01) | Approve one temporary local credential supplied through an environment variable and a Keycloak required action to update the password on first login. | Do not print, commit, or include the secret in seed output; do not reset it on rerun. |
| `G-07` (2026-12-01) | Approve the initial Account fixture as `PAYMENT`/`VND`, with `DEMO-ACC-CUST-001` supplied by the authorized local seed operator as the test-only account number. Require `ACTIVE INDIVIDUAL` Party owner validation and same-key/same-payload replay; conflicting payload returns `409`. | Do not add `account:create` to the Retail customer. Account creation must use existing authorized operator authority; do not widen it implicitly. |
| Local transfer-test fixture (2026-12-15) | Approve a second fixed `PAYMENT`/`VND` account, `DEMO-ACC-CUST-002`, for the same completed `DEMO-CUST-001` local Retail seed, created through the Account owner API with a stable run-scoped idempotency key. | Not a general account-opening capability: the provisioner requires a completed seed, re-verifies Party/primary Account/active Role Assignment, and accepts no caller-supplied Party or account number. Local/test only; no automatic cleanup. |
| `G-08` (2026-12-01, reported) | Owner reports an existing local provisioner operator is available. | Not runtime-verified. A distinct approver, Party/Account owner-service permissions, and exact local target remain to be verified; do not bootstrap or broaden roles implicitly. |
| `G-02` / `G-07` (2026-12-01) | Approve dedicated service authorities for the provisioning workload to create the selected synthetic `INDIVIDUAL` Party and `PAYMENT`/`VND` Account through their owner APIs. | Authority is workload-only and separate from the Retail user's permissions. Exact client IDs/claim names and local target guards must be specified and tested; no direct SQL or broad realm administration. |
| `G-02` / `G-08` (2026-12-01) | Approve `prepare → pending two-person Role Assignment → apply → complete/enable` for the Retail seed. `prepare` creates/links owner records and a disabled Keycloak user; `complete` enables login only after the approved assignment and records are verified. | Every stage is idempotent; failures remain visible as `PARTIAL` and resume with the same key. No automatic cleanup; any cleanup is a separate exact-ID operation. |

## 1. Audit findings

The audit was read-only. No application, database, Keycloak, or seed files were changed for this roadmap; no database or Keycloak state was inspected or modified at runtime as part of this audit.

### 1.1 Identity, roles, and provisioning

- Identity maps a unique `(issuer, subject)` pair to a canonical `user_id`, optional `party_id`, and `ACTIVE`/`DISABLED` status. There is no supported workflow to create this mapping or set its Party link.
- `GET /v1/identity/users` is a read-only directory. Its operator-to-Party allowlist is Identity-owned, and the runtime Identity database role has `SELECT` only. The allowlist grant/revoke administration process is not implemented.
- The private provisioner and CLI support `ASSIGN_ROLE` and `REVOKE_ASSIGNMENT` only. They require an existing active Identity mapping and accept `SELF` scope only; assignment scope must match the target mapping's Party ID. They do not create Keycloak users, Identity mappings, or Party links.
- V4 seeds ten global role codes. Only `RETAIL_CUSTOMER` version 1 is published; its effective permission is `account:read`. The other listed versions are drafts, no Role Assignment is seeded, and no default/privileged user exists. Permissions in `PENDING_IMPLEMENTATION` or `RESTRICTED` status are not effective.
- Role category metadata (`CUSTOMER`, `EMPLOYEE`, `CORPORATE`, `SYSTEM`) is descriptive; it does not identify a user's principal type or prove employment, organization membership, or branch association.
- The user-directory Keycloak role, provisioner CLI `operator`/`approver` client roles, and Identity global Roles are separate authorities. Do not treat any of them as interchangeable.

Evidence: [ADR-014](../adr/ADR-014-role-permission-and-identity-grant-framework.md), [Authorization Data Dictionary](../database/AUTHORIZATION-DATA-DICTIONARY.md), [Identity Provisioner README](../../services/identity-provisioner/README.md), [Identity Service README](../../services/identity-service/README.md), and [User Management UI Plan](../plan/USER-MANAGEMENT-UI-PLAN.md).

### 1.2 Current role and permission status

| Global role/version | Catalog permission set | Current state | Seeding implication |
|---|---|---|---|
| `RETAIL_CUSTOMER` v1 | `account:read` | Published; `SELF` is the only currently verified Identity-backed flow | Only current candidate for an Identity Role Assignment, once the target mapping and Party link exist |
| `RETAIL_CUSTOMER` v2 | `account:read`, `transfer:submit` | Draft | Do not assign or use to claim Transfer authorization |
| `CORPORATE_USER` v1 | `organization:read`, `approval-request:submit` | Draft; organization scope proposed | Does not establish Corporate Membership, Mandate, or approval eligibility |
| `BANK_TELLER` v1 | `branch:read`, `account:create`, `transfer:submit` | Draft; branch scope proposed | Not assignable; branch-scoped assignment is not supported by the current provisioner |
| `BRANCH_MANAGER` v1 | `branch:read`, `branch:admin`, `account:manage`, `transfer:execute` | Draft; includes restricted permission | Do not seed until every permission and enforcement path is approved and active |
| `CUSTOMER_SUPPORT` v1 | `party:read`, `party:update` | Draft; resource ownership enforcement incomplete | Do not assign |
| `OPERATIONS_OFFICER` v1 | `transfer:read`, `payment:reconcile`, `ledger:post`, `ledger:reverse` | Draft; several permissions restricted | Do not assign |
| `PAYMENT_OPERATOR` v1 | `payment:submit`, `payment:reconcile`, `payment:outcome:read` | Draft; submit/reconcile restricted | Do not assign |
| `BANK_AUDITOR` v1 | Audit, report, and balance reads | Draft; branch scope proposed | Do not assign; audit-read policy is separate and not approved |
| `SECURITY_ADMIN` v1 | Identity principal/role/grant operations | Draft; role/grant administration restricted | Do not seed as an application administrator |
| `PLATFORM_ADMIN` v1 | None | Draft; no `GLOBAL` scope exists | Never infer or create a system-wide administrator from this catalog |

`ACTIVE` permissions are not enough by themselves: the Role Version must also be published and the target Role Assignment must be valid. The supported permission lifecycle and exact code list remain in the data dictionary.

### 1.3 Keycloak and existing seed material

- `deploy/local/keycloak/realm-core-banking.json` declares clients and client roles; it does not declare demo users. Importing it is not an update mechanism for an already-existing realm.
- `core-banking-web` is the interactive user client. `identity-provisioner-cli` is a separate public CLI client with Device Authorization Grant and separately assigned `operator`/`approver` roles. `core-banking-web:user-directory-reader` is read-only directory authority.
- Local PostgreSQL bootstrap scripts create service database roles/schemas. They do not create business users, Parties, Accounts, Memberships, Mandates, or Identity mappings.
- Identity V4 seeds catalog data, not users or assignments. Corporate V5 adds nullable canonical `membership.user_id` while retaining the legacy subject; it does not populate existing rows.
- Existing focused tests use isolated test data, but there is no repository-owned end-to-end demo-user seed that creates a Keycloak user, Identity mapping, Party, and owner-service records together.

### 1.4 Owner-service and authorization gaps that block safe demo seeding

| Area | Evidence-based current state | Gate before a seed runner may use it |
|---|---|---|
| Customer Party | Party owns Party creation and profile data. The approved Identity link policy permits only an `ACTIVE` `INDIVIDUAL` Party; the exact service-authenticated validation contract remains open. | Use the Party owner API and validate status/type; never invent or directly insert Party IDs. Synthetic data only. |
| Account opening | The design contract says `POST /v1/accounts` accepts Party, account type and currency; requires owner validation and idempotency. The current request is `(partyId, accountNumber)`, and persistence hard-codes `PAYMENT`/`VND`. `account:create` still uses provisional JWT claims; the create path does not validate Party ownership or implement the documented idempotency contract. | Reconcile the API contract, authorization and owner validation, and idempotency before using account opening as an acceptance path. Do not bypass these gaps with SQL. |
| Corporate | Corporate owns `role_code`, Membership, Mandate, and Maker/Checker. Membership should reference canonical `userId`; existing unverified subjects must be preserved and fail closed. Active Membership and Mandate are independently required for approver eligibility. | Approve exact `role_code`, `mandate_scope`, approval-level mapping, and read-only migration impact procedure. Use Corporate APIs. Keep maker and checker as distinct mapped users. |
| Staff and branches | No employee aggregate/service or employee-to-branch mapping was found. Branch authorization still uses provisional service claims; `BANK_TELLER` and `BRANCH_MANAGER` are drafts. | Identify the employee source of truth and approve branch role/scope semantics before creating staff-to-branch assignments. |
| Other banking roles | Customer support, operations, payment, auditor, security, and platform roles are draft or include pending/restricted permissions. | Exclude from the first seed unless each underlying service contract, permission status, and resource-scope enforcement is separately approved. |
| Directory access | Reader role and explicit Party allowlist are implemented for read-only directory access; allowlist write operations are not. | Keep this out of the seed runner until a ticketed, auditable allowlist grant/revoke procedure is approved. |

The Account API discrepancy is visible in [API-CONTRACTS.md](../api/API-CONTRACTS.md), [CreateAccountRequest.java](../../services/account-service/src/main/java/com/banking/platform/account/web/CreateAccountRequest.java), [AccountAuthorizationService.java](../../services/account-service/src/main/java/com/banking/platform/account/application/AccountAuthorizationService.java), and [JdbcAccountRepository.java](../../services/account-service/src/main/java/com/banking/platform/account/persistence/JdbcAccountRepository.java).

### 1.5 Existing verification baseline

Focused Identity, provisioner, Account, Corporate, Party, Branch, and CLI tests exist. CI runs Maven verification, including the full reactor; the inspected workflow does not run frontend tests, lint, or build. This audit did not execute builds, tests, migrations, or runtime probes.

Relevant commands for future approved work:

```bash
./mvnw -f services/identity-service/pom.xml verify
./mvnw -f services/identity-provisioner/pom.xml verify
./mvnw -f services/party-service/pom.xml verify
./mvnw -f services/account-service/pom.xml verify
./mvnw -f services/corporate-service/pom.xml verify
./mvnw -f services/branch-service/pom.xml verify
./mvnw -f tools/identity-provisioner-cli/pom.xml verify
./mvnw -B -ntp clean verify
npm --prefix frontend test
npm --prefix frontend run lint
AUTH_KEYCLOAK_ISSUER=https://idp.example/realms/core-banking \
  AUTH_URL=https://banking.example npm --prefix frontend run build
```

The build command uses non-production placeholder HTTPS URLs required by the existing production-build URL validation. Do not put credentials in any command, committed file, or report.

## 2. Approval gates before implementation

These are decisions, not implementation assumptions. The approved directions in ADR-014 and the User Management UI Plan remain in force; this roadmap does not approve any migration or runtime change.

| Gate | Decision required |
|---|---|
| `G-01` Test personas | Approve which minimum flows to test, how many users per persona, candidate codes/usernames/emails, and whether example `.test` addresses are acceptable |
| `G-02` Identity lifecycle | Approve the private, audited workflow that creates an Identity mapping and sets or changes a Party link after validation; specify partial-failure, retry, reconciliation, and disable behavior |
| `G-03` Keycloak administration | Approve local-only user creation, temporary credential/reset behavior, service-account fine-grained permissions, operator assignment, and secret source; no password or admin secret is to be committed |
| `G-04` Role activation | For each requested persona, approve the exact published Role Version, permission statuses, scope, and resource-service enforcement evidence; do not activate permissions by implication |
| `G-05` Corporate flow | Approve Corporate `role_code`, `mandate_scope`, policy levels, maker/checker fixture, and the evidence-based handling of legacy `subject` values |
| `G-06` Employee flow | Identify employee source of truth and approve employee-to-branch link, role set, branch assignment validation, and staff lifecycle |
| `G-07` Account opening | Resolve design/runtime request mismatch, Party owner check, allowed account-number source, idempotency contract, authorization model, and audit requirements |
| `G-08` Local data lifecycle | Approve seed ownership, repeat-run behavior, partial-run recovery, exact-scope cleanup, disable/revoke policy, and proof the process cannot target a production realm/database |
| `G-09` Directory administration | Define the ticketed, audited allowlist grant/revoke process separately; do not give the seed runner write access to the reader allowlist |

## 3. Candidate demo-principal matrix

The following is a planning template, not a selected or provisioned user list. Principal codes, Account fixture codes, and usernames are examples only; `example.test` is reserved for testing. No actual bank `account_number`, password, real email address, or Account record is allocated here. The owner must approve the final rows and values at `G-01` and `G-07`.

| Candidate principal code | Candidate Account fixture code (not `account_number`) | Candidate username / email | Persona and Keycloak authority | Identity Role / effective permissions | Required owner-service links | Target status if approved | Proposed seed source | Current readiness |
|---|---|---|---|---|---|---|---|---|
| `DEMO-CUST-001` | `DEMO-ACC-CUST-001` (approved local/test account number) | `demo-customer-01` / `demo-customer-01@example.test` | Retail customer; `core-banking-web` | `RETAIL_CUSTOMER` v1; `account:read SELF` only | Active Identity mapping to an `ACTIVE INDIVIDUAL` Party; a `PAYMENT`/`VND` Account owned by that Party | Keycloak user, Identity mapping, Role Assignment, Party, and Account may be `ACTIVE` only after all gates pass | Keycloak Admin API; private Identity lifecycle; Party and Account owner APIs; approved CLI assignment flow | Selected local/test fixture; lifecycle, authorization wiring, and retry/target safeguards remain to be implemented and verified |
| `DEMO-CORP-MAKER-001` | Not allocated; only if the approved Corporate flow needs an Account | `demo-corp-maker-01` / `demo-corp-maker-01@example.test` | Corporate maker; `core-banking-web` | `CORPORATE_USER` v1 is draft; proposed `ORGANIZATION`; no effective grant | Active Identity mapping; Corporate organization, Membership and approved maker mandate | No active Role Assignment until an approved Role Version is published; Corporate records only after policy approval | Keycloak Admin API; private Identity lifecycle; Corporate owner APIs | Blocked by role and Corporate-policy gates |
| `DEMO-CORP-CHECKER-001` | Not allocated; only if the approved Corporate flow needs an Account | `demo-corp-checker-01` / `demo-corp-checker-01@example.test` | Separate corporate checker; `core-banking-web` | `CORPORATE_USER` v1 is draft; proposed `ORGANIZATION`; no effective grant | Different `userId` from maker; active Membership and matching checker Mandate/policy level | No active Role Assignment until approval; Membership/Mandate active only for an approved test policy | Keycloak Admin API; private Identity lifecycle; Corporate owner APIs | Blocked; never reuse maker credentials or identity |
| `DEMO-TELLER-001` | N/A for an initial role-only test | `demo-teller-01` / `demo-teller-01@example.test` | Teller; interactive web client | `BANK_TELLER` v1 is draft; proposed `BRANCH`; permissions are not effective | Approved employee record and active branch assignment | Do not create until workforce and branch-scope gates pass | Keycloak Admin API plus future approved employee/Identity/Branch owner APIs | Blocked by missing employee source and unsupported branch scope |
| `DEMO-BRANCH-MGR-001` | N/A for an initial role-only test | `demo-branch-manager-01` / `demo-branch-manager-01@example.test` | Branch manager; interactive web client | `BRANCH_MANAGER` v1 is draft; proposed `BRANCH`; contains restricted permissions | Approved employee record and branch assignment | Do not create until every sensitive permission and enforcement path is approved | Keycloak Admin API plus future approved employee/Identity/Branch owner APIs | Exclude until all sensitive permissions and enforcement paths are approved |
| `DEMO-ID-OPERATOR-001` | N/A | `demo-id-operator-01` / `demo-id-operator-01@example.test` | Provisioner operator; `identity-provisioner-cli:operator` | No global Role implied; an active Identity mapping is still required | Designated operator subject to separate realm-admin assignment | Local Keycloak account enabled and Identity mapping active only after operator designation | Keycloak Admin API by realm administrator; private Identity lifecycle | Conditional operational fixture; cannot create other mappings with current CLI |
| `DEMO-ID-APPROVER-001` | N/A | `demo-id-approver-01` / `demo-id-approver-01@example.test` | Provisioner approver; `identity-provisioner-cli:approver` | No global Role implied; active mapping required | Must be a different Identity principal from the request actor | Local Keycloak account enabled and Identity mapping active only after separate approver designation | Keycloak Admin API by realm administrator; private Identity lifecycle | Conditional; must remain separate from operator for two-person approval |
| `DEMO-DIR-READER-001` | N/A | `demo-dir-reader-01` / `demo-dir-reader-01@example.test` | Read-only directory operator; `core-banking-web:user-directory-reader` | No global Role implied | Active Identity mapping plus explicitly granted Party allowlist entry | Reader role and allowlist entry active only after separate approval and audited grant | Keycloak Admin API by realm administrator; private Identity lifecycle; separate allowlist administration | Conditional; out-of-band allowlist process is not yet defined |

These remaining catalog personas are explicitly **not in the initial candidate seed**: `CUSTOMER_SUPPORT`, `OPERATIONS_OFFICER`, `PAYMENT_OPERATOR`, `BANK_AUDITOR`, `SECURITY_ADMIN`, and `PLATFORM_ADMIN`. They stay uncreated until a test requirement and every relevant permission/scope gate are approved. This avoids creating additional users solely because a role code exists.

No separate `SECURITY_ADMIN` or `PLATFORM_ADMIN` principal is proposed. Do not turn CLI client roles into system administrator authority.

For every candidate, the Identity mapping key is the configured `core-banking` realm issuer plus the Keycloak subject, mapped to a canonical `user_id`; username/email and the candidate principal code are not Identity keys or authorization evidence.

## 4. Proposed seed design and safety invariants

After the gates are approved, use a local/test-only orchestration command that calls the owning services and the private provisioning boundary. It must not be a Flyway seed migration and must not write business rows directly with SQL.

### Approved initial Retail workflow (2026-12-01)

1. An authenticated active operator calls `prepare` with the fixed seed code, reason, ticket reference, and idempotency key. The command accepts no arbitrary target URLs, user IDs, Party IDs, or account numbers.
2. The private provisioning workload creates a disabled Keycloak user with a temporary environment-supplied password and mandatory `UPDATE_PASSWORD` action. A retry must not reset an existing user's password or enable login. After all owner records and the approved assignment pass verification, `complete` enables the user while retaining the action so the customer must replace the temporary password at first sign-in.
3. The workload creates the synthetic `INDIVIDUAL` Party through Party Service, validates its `ACTIVE` status through the Party reference owner API, then creates the Identity mapping keyed by the configured issuer and Keycloak subject. Existing mappings with mismatched Party/status fail with conflict; they are never silently relinked.
4. Account Service creates the fixed `PAYMENT`/`VND` Account using `DEMO-ACC-CUST-001`, after independently validating the Party through the owner API. `Idempotency-Key` replays the prior response for the same payload and returns `409` for a changed payload.
5. The provisioner creates a pending Role Assignment request for the approved published `RETAIL_CUSTOMER` v1 and `account:read SELF` scoped to the Party. A distinct approver must approve it; the operator applies it through the existing workflow.
6. The operator calls `complete`. It verifies the Party, Identity mapping, Account, and active Role Assignment before enabling the Keycloak user. Only then is the seed reported complete.
7. If any external operation fails, persist its stage and non-secret error code as `PARTIAL`; a retry uses the same deterministic keys and resumes without duplicates. Do not report `SUCCESS` until `complete` passes. The seed tool never deletes resources automatically.

For local transfer UI testing only, after the seed reaches `COMPLETED`, an active operator may request the second fixed Account (`DEMO-ACC-CUST-002`) through `POST /internal/v1/retail-seeds/{runId}/secondary-account`. The provisioner rechecks the completed run and approved assignment; Account Service independently validates the active Individual Party and uses the dedicated account-seed service role. Replays use the same run-scoped key. This does not grant transfer authority or enable a transfer by itself.

The provisioning workload uses only dedicated service authorities for these local seed owner operations. The Retail user's Role Assignment does not include `party:create`, `account:create`, or any global scope. Service credentials and the temporary password are supplied through ignored local environment configuration; no credential is stored in the repository or seed manifest.

1. Require an explicit local/test environment marker and positively verify the configured Keycloak issuer, realm, and database target before any write. Refuse non-local targets; fail loudly rather than falling back.
2. Create or look up the Keycloak user through the approved Keycloak Admin API adapter. The checked-in realm JSON remains client/configuration-only and contains no user credentials.
3. Create or look up synthetic Party/Organization/Branch records through their owner APIs only, after validating exact type/status and approved identifiers.
4. Create or look up the Identity mapping using the authenticated Keycloak `(issuer, subject)`. Set a Party link only after Party Service confirms an `ACTIVE INDIVIDUAL` Party. Never accept a caller-supplied UUID as proof.
5. Apply only an approved, published Role Version whose permissions are all `ACTIVE` and whose scope the provisioner explicitly supports. Keep the existing two-person approval and audit for Role Assignment changes.
6. Create Account, Corporate Membership/Mandate, or branch employment records only through the owning API and only after their gates. Never bypass service authorization with SQL.
7. Grant directory allowlist entries only through a separate approved administration workflow; the seed command cannot write the allowlist.
8. Use deterministic fixture keys scoped by environment, persona, and operation. Same key/same payload returns the prior result; same key/different payload returns a conflict. Re-running must not create duplicate users, mappings, Parties, Accounts, Memberships, Mandates, or Role Assignments.
9. Record a manifest containing non-secret resource IDs, operation outcomes, and correlation IDs. Do not record passwords, access tokens, client secrets, or recovery codes.
10. On partial failure, report the exact completed steps and a retry/reconciliation action. Never claim success-shaped completion. Cleanup is a separate, exact-ID, owner-approved operation; it revokes/disables and preserves audit history rather than deleting broadly.

### Required run order

```text
approved local target
  -> Keycloak test user
  -> owner-service synthetic Party/Organization/Branch
  -> Identity mapping + validated Party link
  -> approved Role Assignment (dual approval where required)
  -> Account / Membership / Mandate / employee link via owner API
  -> frontend and service-level verification
```

The order may be adjusted only when the finalized service contracts require it. Corporate users remain individual Identity principals linked to their own approved `INDIVIDUAL` Party; Corporate Organization and Membership are separate Corporate-owned references.

## 5. Phased task plan

Task IDs are stable within this roadmap. A task may start only when every listed dependency is complete and its approval gate is recorded.

### Phase 0 — Approve scope and contracts

| Task | Depends on | Planned affected files / artifacts | Acceptance criteria |
|---|---|---|---|
| [x] `SEED-01` Approve the minimum persona list and synthetic identifiers | None | `docs/plans/01-IDENTITY-ACCOUNT-SEEDING.md`; decision record in the existing user-management plan | Owner records each included/excluded persona, count, candidate code, username/email rule, and local-only boundary. No passwords or production users are approved by this task. |
| [ ] `SEED-02` Specify private Identity/Keycloak lifecycle contracts | `SEED-01` | `docs/plan/USER-MANAGEMENT-UI-PLAN.md`; Identity and provisioner API docs; future Identity/provisioner migrations and adapters | Contract covers mapping create/lookup, Party-link set/change, user enable/disable, exact identities, authorization, idempotency, audit, partial failure, retry/reconciliation, and least-privilege Keycloak service-account permissions. |
| [ ] `SEED-03` Approve the role-per-persona and domain relationship matrix | `SEED-01`, `SEED-02` | `docs/database/AUTHORIZATION-DATA-DICTIONARY.md`; `docs/adr/ADR-014-role-permission-and-identity-grant-framework.md`; Corporate and Branch policy docs | Every permission is already enforced or explicitly remains blocked. Corporate maker/checker are separate users with approved Membership/Mandate; staff have an authoritative employee/branch relationship. No `GLOBAL` scope or implicit privilege is introduced. |
| [ ] `SEED-04` Reconcile Account opening contract and authorization | `SEED-01` | `docs/api/API-CONTRACTS.md`; Account Service API, authorization, service, repository, and tests | Runtime and design agree on request fields, Party ownership validation, authorization, idempotency, audit, errors, and allowed account-number source. Tests cover same-key replay and payload conflict. |
| [ ] `SEED-05` Approve local credential and fixture lifecycle | `SEED-01`, `SEED-02` | `deploy/local/` configuration docs; proposed local seed command and README | Local secrets stay in ignored environment configuration; command has a positive local-target guard, a safe retry/recovery contract, and exact-resource cleanup. No broad reset or production-capable default. |

### Phase 1 — Build the controlled lifecycle capability

| Task | Depends on | Planned affected files | Acceptance criteria and tests |
|---|---|---|---|
| [ ] `SEED-10` Add private Identity mapping lifecycle operations | `SEED-02`, `SEED-03`, `SEED-05` | `services/identity-service/src/main/java/.../application`, `.../persistence`, `.../web`; additive Identity migration; Identity README/tests | Identity creates/updates mappings only through the dedicated provisioner boundary; enforces unique issuer/subject, active status, immutable audit, and explicit Party-link rules. Runtime Identity role remains read-only. Verify with `./mvnw -f services/identity-service/pom.xml verify`. |
| [ ] `SEED-11` Add owner-validated Party-link and lookup adapter | `SEED-02`, `SEED-03` | Identity/provisioner integration adapters and configuration; Party owner API contract/tests | Party ID is validated through an authenticated Party owner API; only approved active `INDIVIDUAL` Parties can be linked. Timeout, not-found, wrong type/status, and unavailable-service cases fail closed. Verify Identity, Party, and provisioner module suites. |
| [ ] `SEED-12` Add Keycloak user lifecycle adapter with least privilege | `SEED-02`, `SEED-05` | `services/identity-provisioner/.../integration`; local Keycloak configuration/docs; adapter tests | Only approved local/test user operations are enabled; no realm-admin privilege, password/token persistence, or credentials in logs. Retries converge on the same `(issuer, subject)` mapping and expose partial state. Verify with provisioner tests and a local-only Keycloak integration test. |
| [ ] `SEED-13` Extend durable lifecycle state, approval, and reconciliation | `SEED-02`, `SEED-10`, `SEED-11`, `SEED-12` | Additive Identity provisioning migrations; provisioner application/persistence/tests | Cross-system steps are durable, idempotent and auditable; failed Keycloak/Party/Identity steps can be resumed safely; completed steps are not duplicated. Preserve migration history; no reset. Verify provisioner PostgreSQL integration tests. |
| [ ] `SEED-14` Publish only the approved Role Versions and assignment paths | `SEED-03`, `SEED-10`, `SEED-13` | Role catalog migration only if approved; Identity Data Dictionary; provisioner validation/tests | Role Version contents and permission statuses exactly match recorded approval. Unsupported scope and inactive permission fail closed. No direct grants, `GLOBAL`, default privileged assignment, or role-category inference. Verify Identity and provisioner suites. |

### Phase 2 — Create owner-service fixtures

| Task | Depends on | Planned affected files | Acceptance criteria and tests |
|---|---|---|---|
| [ ] `SEED-20` Implement the Account contract and secure fixture path | `SEED-04`, `SEED-10`, `SEED-11`, `SEED-14` | `services/account-service/src/main/java/.../{application,domain,integration,persistence,web}`; Account API docs/tests | Customer Account opening follows the approved API, Identity/authorization decision, Party-owner check, idempotency, audit, and VND/type restrictions. No account is created through direct SQL. Verify with `./mvnw -f services/account-service/pom.xml verify` and Account integration tests. |
| [ ] `SEED-21` Add the Corporate maker/checker fixture path | `SEED-03`, `SEED-10`, `SEED-11`, `SEED-14` | Corporate Membership/approval APIs, Identity client contracts, Corporate migrations only if separately approved, tests | Uses canonical `userId`; verifies active Membership and Mandate; maker and checker are distinct. A read-only impact query precedes any Membership data migration; unresolved legacy rows are preserved and fail closed. Verify Corporate and Identity suites. |
| [ ] `SEED-22` Add staff/branch fixtures only after workforce policy | `SEED-03`, `SEED-10`, `SEED-14` | Approved employee source module (not identified in this audit), Branch Service, Identity/provisioner, tests | Branch scope is validated against Branch owner data; employee association has an approved source of truth; branch authorization is enforced by the owning service before a staff fixture is accepted. Verify Branch and relevant Identity/provisioner suites. |
| [ ] `SEED-23` Define the separate directory allowlist administration procedure | `SEED-05` | Identity administration documentation and tests; no runtime allowlist write path unless separately approved | Grant/revoke requires an identified actor, ticket, reason, immutable audit, exact Party scope, and revocation-only behavior. The user-directory runtime role remains `SELECT` only. |

### Phase 3 — Idempotent local seed and end-to-end verification

| Task | Depends on | Planned affected files | Acceptance criteria and tests |
|---|---|---|---|
| [ ] `SEED-30` Implement the local seed manifest and runner | `SEED-05`, `SEED-10`–`SEED-14`, and the selected domain tasks `SEED-20`–`SEED-23` | Proposed `deploy/local/seed/` runner, manifest template, `.env.example` only for variable names, local README | Runner is local/test-only; does not embed credentials or user passwords; calls owner APIs and private provisioner; supports dry-run, stable idempotency keys, structured step results, and exact-target checks. It is not a Flyway migration. |
| [ ] `SEED-31` Prove rerun and recovery behavior | `SEED-30` | Seed-runner tests and local integration tests | Two runs with identical manifest create no duplicates; same idempotency key with changed payload fails explicitly; injected failure resumes without repeating completed side effects; manifest contains no secrets. |
| [ ] `SEED-32` Exercise the approved customer and corporate flows end to end | `SEED-31`, selected domain tasks | Identity, Party, Account, Corporate, provisioner, CLI, and frontend tests/docs | Verify login, active Identity mapping, expected grant, owner-bound resource, separate Corporate maker/checker, approval result, and audit. Omit blocked staff roles rather than mocking them as effective. Run relevant module suites, frontend tests/lint/build, then `./mvnw -B -ntp clean verify`. |
| [ ] `SEED-33` Record operator runbook and safe cleanup | `SEED-31`, `SEED-32` | `deploy/local/` README/runbook; Identity and provisioner README | Documents prerequisites, exact command, expected outputs, recovery, disable/revoke/cleanup by recorded IDs, and prohibited reset/deletion commands. A second operator can reproduce the local flow without seeing a secret in logs or source control. |

### Dependency outline

```text
SEED-01
  ├─ SEED-02 ─ SEED-10 ─ SEED-11 ─ SEED-13 ─ SEED-14
  │                └──── SEED-12 ─┘
  ├─ SEED-03 ───────────────────────────┘
  ├─ SEED-04 ─ SEED-20
  └─ SEED-05 ─ SEED-12 / SEED-23

SEED-20 ───────────────┐
SEED-21 ───────────────┼─ selected fixture tasks -> SEED-30 -> SEED-31 -> SEED-32 -> SEED-33
SEED-22 (if approved) ─┤
SEED-23 (if reader selected) ┘
```

`SEED-22` is optional and must not block a customer/corporate-only test set if staff policy is still unresolved. `SEED-23` is required only if directory-reader testing is selected. `SEED-30` depends only on the domain fixture tasks explicitly selected at `SEED-01`.

## 6. Definition of done

- The owner has recorded decisions for every included persona, role version, permission, scope, credential process, and local target.
- The seed process uses only owner APIs and the dedicated private provisioning boundary; no direct SQL, Flyway demo-user migration, realm reset, or production target is possible.
- Identity mapping and Party-link rules are validated against authoritative owners, and Corporate membership is based on canonical `userId`.
- Account opening matches the documented and implemented contract, including Party ownership, authorization, audit, and idempotency.
- Repeated identical seed runs converge without duplicate or privileged records; conflicting input and partial failure are reported explicitly and recoverably.
- Operator/approver separation, immutable audit, and least-privilege database/Keycloak authority remain enforced.
- All selected module tests, frontend checks, and full Maven verification pass; local E2E evidence is recorded without secrets.
- No draft/restricted role is used as if it were effective, no global administrator is created, and no unresolved role/persona is silently included.

## 7. Explicit exclusions

- No implementation, migration, seed script, user, Role Assignment, Party, Account, Corporate Membership/Mandate, employee record, or allowlist entry is created by this roadmap.
- No role/permission is activated, published, or broadened.
- No production, shared, or unknown database/Keycloak realm is targeted.
- No change is made to unrelated frontend UX, service architecture, secrets, or business policies.
