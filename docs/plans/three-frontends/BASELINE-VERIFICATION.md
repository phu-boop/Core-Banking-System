# T001 — Source-Verified Frontend and Backend Baseline

**Verified:** 2026-12-22  
**Scope:** Current sidebar routes, frontend API boundaries, backend endpoints, authorization enforcement, tests, and blockers.  
**Method:** Static source and test inspection. No live Keycloak realm or deployed service was available; environment provisioning and runtime reachability remain `NEEDS VERIFICATION`.

## 1. Route inventory

Compared the three current navigation definitions with their page/dynamic route handlers. All **20** sidebar destinations resolve to an app route and have a task in the master plan.

| App | Sidebar route | Route/capability implementation | Baseline result |
|---|---|---|---|
| Internet Banking | `/` | `apps/internet-banking/src/app/page.tsx` | Existing authenticated dashboard; account and notification summaries only. No recent activity unless a dedicated history contract is verified. |
| Internet Banking | `/accounts` | `apps/internet-banking/src/app/accounts/page.tsx` | Existing account list and posted-balance integration. Do not call posted balance “available.” |
| Internet Banking | `/transfers/internal` | `apps/internet-banking/src/app/transfers/internal/page.tsx` | Existing internal transfer form and same-origin BFF; details below. |
| Internet Banking | `/corporate` | `apps/internet-banking/src/app/corporate/page.tsx` | Authenticated blocked page; corporate backend has partial organization/membership/approval endpoints but no verified organization discovery flow. |
| Internet Banking | `/notifications` | `apps/internet-banking/src/app/notifications/page.tsx` | Existing inbox and mark-read integration; no customer-facing standalone detail endpoint was found. |
| Internet Banking | `/transactions` | `apps/internet-banking/src/app/transactions/page.tsx` | Authenticated blocked page; no customer-authorized transaction-list contract verified. |
| Admin Portal | `/` | `apps/admin-portal/src/app/page.tsx` | Admin-specific shell and capability cards; no aggregate admin dashboard API. |
| Admin Portal | `/users` | `apps/admin-portal/src/app/[feature]/page.tsx`, `src/lib/capabilities.mjs` | Directory API exists but its permission is tied to `core-banking-web` and active Party-scoped access; not an Admin directory grant. Provisioning is private. |
| Admin Portal | `/roles` | Dynamic capability route | No public role-management API. Private Identity Provisioner workflow exists for operator/approver use. |
| Admin Portal | `/branches` | Dynamic capability route | Branch list/get/create APIs exist, with scoped read and a service-specific catalog-admin role; Admin Portal grant mapping and lifecycle coverage are not established. |
| Admin Portal | `/accounts` | Dynamic capability route | Account API supports customer-self reads and exact-account manage grants; no Admin staff lookup/policy contract is established. |
| Admin Portal | `/operations` | Dynamic capability route | Reporting API exists, but it is not an operations health/incident aggregation API. |
| Admin Portal | `/audit` | Dynamic capability route | Audit search API exists under `audit:read`; Admin grant mapping, redaction, audit-of-audit, and pagination semantics need verification. |
| Teller Portal | `/` | `apps/teller-portal/src/app/page.tsx` | Authenticated Teller shell; current identity shape does not establish an employee-to-branch assignment. |
| Teller Portal | `/customers` | Dynamic capability route | Party lookup by known Party ID exists; no staff/branch-scoped search/list contract was found. |
| Teller Portal | `/accounts` | Dynamic capability route | Account APIs are customer-self/resource scoped; no Teller branch/customer lookup policy is established. |
| Teller Portal | `/cash/deposit` | Dynamic capability route | No teller cash deposit contract. The retail transfer service is account-to-account Ledger posting, not cash-drawer deposit. |
| Teller Portal | `/cash/withdrawal` | Dynamic capability route | No teller cash withdrawal/funds/cash-drawer contract. A transfer enum value is not a teller cash API. |
| Teller Portal | `/receipts` | Dynamic capability route | No receipt controller or verified receipt retrieval/reprint contract found. |
| Teller Portal | `/history` | Dynamic capability route | No Teller-scoped history API found. Transfer lookup is by known transfer ID; Ledger endpoints are internal. |

## 2. Existing API contracts and authorization

| Capability | Backend API found in source | Authorization/scope found in source | Classification and frontend gate |
|---|---|---|---|
| Customer account list | `GET /v1/accounts`; response is an `AccountListResponse` | Account authorization resolves active identity and requires `account:read` with `SELF` scope equal to the caller's Party ID. | Implemented for customer-owned accounts; keep staff lookup blocked. |
| Account detail | `GET /v1/accounts/{accountId}` | Loads account then requires the caller's Party ID to match the account Party. | Implemented for customer-owned account details. |
| Account balance | `GET /v1/accounts/{accountId}/balance` | Balance service uses the account/identity authorization path; UI contract exposes posted balance, not available funds. | Implemented only for verified account scope and posted semantics. |
| Account lifecycle | `POST /v1/accounts/{accountId}/block` and `/unblock` | Requires `account:manage` scoped to the exact `ACCOUNT` ID. | Backend mutation endpoint exists; not a general Admin/Teller account-operation contract. |
| Retail internal transfer | `POST /v1/transfers/internal` with required `Idempotency-Key`; GET by transfer ID; POST reconcile | Requires active identity, `transfer:submit` on `SELF`, read/manage on each exact source/destination `ACCOUNT`, and read/manage on processing `BRANCH`. The service validates ownership/status/currency when identity/account clients are configured. | Implemented for existing retail internal-transfer flow; retain confirmation and authoritative status/reconciliation. |
| Transfer outcome | Same transfer endpoints | Backend keeps ambiguous Ledger outcomes in `PROCESSING`; reconcile checks operation key and can settle, fail, or remain processing. | A timeout is not a confirmed failure. No generic transaction-history list is implied by transfer lookup. |
| Customer notifications | `GET /v1/notifications?limit=...`; `POST /v1/notifications/{notificationId}/read` | Controller resolves the active identity user ID; service scopes inbox/read to that user. Default list limit is 50. | Implemented inbox/read; unread summary is limited to returned items. No public `GET /{notificationId}` detail route was found. |
| Corporate organization | `POST /v1/organizations`; `GET /v1/organizations/{organizationId}` | Create/read use corporate permissions/grants in the organization service. The controller has no current-user organization list route. | Partial backend support; discovery remains a blocker for customer Corporate landing. |
| Corporate membership/mandate | `GET/POST /v1/organizations/{organizationId}/members`; `POST .../members/{membershipId}/mandates` | Current list/create/mandate service requires organization-scoped membership-management permission. It is not a self-service list of the current member's organizations. | Partial backend support; do not infer membership from profile or expose admin operations as customer self-service. |
| Corporate approvals | `POST/GET /v1/organizations/{organizationId}/approval-requests`, decisions and per-request history | Organization-scoped approval request/policy permissions and workflow checks exist. | Workflow building blocks exist; end-to-end member discovery, mandate, transfer execution, and UI-facing permission policy remain to verify. |
| Identity current principal | `GET /v1/identity/me` | Returns `userId`, optional `partyId`, and scoped grants. It does not expose a distinct employee record or explicit employee-to-branch assignment contract. | Useful identity evidence, not proof of Teller assignment. |
| User directory | `GET /v1/identity/users?userId&offset&limit` | Requires authority `core-banking-web:user-directory-reader`, active identity mapping, and active Party-scoped directory access; limit is 1–100. Identity security maps the `core-banking-web` client role to that authority. | Partial backend capability; not proven for `core-banking-admin` and not complete provisioning. |
| Identity provisioning | `/internal/v1/provisioning/dry-runs`, `/requests`, `/requests/{id}`, `/approve`, `/apply` | Private controller requires `operator` and/or `approver` authorities; it includes a multi-person workflow. | Keep private; do not proxy these routes to the browser or treat them as a public Admin API. |
| Branch catalog | `GET /v1/branches`, `GET /v1/branches/{branchId}`, `POST /v1/branches` | Read requires Identity `branch:read` grants scoped to `BRANCH`; create requires `branch-service:branch-catalog-admin`. Controller has no update/delete operation. | Partial backend capability; Admin role/client mapping and wider catalog scope are not verified. |
| Audit records | `GET /v1/audit/records` with actor/resource/organization/branch filters and `limit`; internal write route | Read requires `audit:read` in `audit_permissions` or `audit_grants`; endpoint returns a list and has no page/offset parameter. | Search exists, but Admin mapping, result redaction, retention, audit-of-audit, and scaling/pagination must be verified before UI integration. |
| Reports | `GET /v1/reports/{reportType}` with date/range/scope/page parameters; export POST | Requires `report:{reportType}:read` plus requested organization/account/branch scope claims. | Not equivalent to operational health monitoring or customer/Teller transaction history until report types, data, scope, and semantics are verified. |
| Party lookup | `GET /v1/customers/{partyId}` | Requires `party:read` resource scope for the exact Party ID. No collection/search route exists in this controller. | Does not satisfy Teller customer search. |
| Ledger | Internal `/internal/ledger` journal post/read, reversal, balance, operation lookup | Explicit internal Ledger authorities; endpoints are not channel-facing customer/Teller history or cash APIs. | Never call directly from browser or use to fabricate history. |
| Teller cash/receipt/history | No teller-specific controller/API was found in the service source inventory. `RetailTransferType` contains `DEPOSIT`/`WITHDRAWAL`, but `RetailTransferService` posts an internal source-account-to-destination-account journal. | No teller identity/branch cash authorization, cash drawer, receipt, or teller history contract verified. | Keep `/cash/deposit`, `/cash/withdrawal`, `/receipts`, and `/history` blocked. |

## 3. Authentication and immediate security gate

- Each app uses Auth.js with Keycloak Authorization Code + PKCE, state, and nonce checks; each has a distinct HTTP-only session cookie name. Default client IDs in source are `core-banking-web`, `core-banking-admin`, and `core-banking-teller`. Actual realm clients, redirect URIs, audiences, roles, secrets, and deployed URLs were not inspected and remain `NEEDS VERIFICATION`.
- Admin and Teller identity/configuration must not be inferred from the configured client ID. Backend authorization and explicit resource scope remain authoritative.
- **BLOCKER:** `frontend/apps/internet-banking/src/auth.ts` line 69 logs the complete Auth.js `token` and OAuth `account` objects from the JWT callback. These objects can contain access and ID tokens. Do not run real-user auth flows, share logs, or deploy this configuration until the sensitive debug logging is removed and verified absent. This baseline task documents the finding; it does not change application code.
- The previous report's statement that the legacy frontend token log was removed does not establish that the current Internet Banking app is safe; this source check found a separate current logger.

## 4. Source and test evidence

### Frontend

- Sidebar sources: [`Internet Banking`](../../../frontend/apps/internet-banking/src/components/channel.tsx), [`Admin`](../../../frontend/apps/admin-portal/src/app/page.tsx), and [`Teller`](../../../frontend/apps/teller-portal/src/app/page.tsx).
- Dynamic capability route sources: [`Admin feature route`](../../../frontend/apps/admin-portal/src/app/%5Bfeature%5D/page.tsx), [`Teller catch-all route`](../../../frontend/apps/teller-portal/src/app/%5B...feature%5D/page.tsx), [`Admin capabilities`](../../../frontend/apps/admin-portal/src/lib/capabilities.mjs), and [`Teller capabilities`](../../../frontend/apps/teller-portal/src/lib/capabilities.mjs).
- Existing Internet Banking BFF routes are under [`apps/internet-banking/src/app/api`](../../../frontend/apps/internet-banking/src/app/api). The shared server-only HTTP boundary is [`backend-api.ts`](../../../frontend/apps/internet-banking/src/lib/backend-api.ts), with runtime parsers in [`api-contracts`](../../../frontend/packages/api-contracts/src/index.mjs).
- Auth configuration sources: [`Internet Banking`](../../../frontend/apps/internet-banking/src/auth.ts), [`Admin`](../../../frontend/apps/admin-portal/src/auth.ts), [`Teller`](../../../frontend/apps/teller-portal/src/auth.ts).

### Backend

- Account endpoint and scope: [`AccountController`](../../../services/account-service/src/main/java/com/banking/platform/account/web/AccountController.java), [`AccountAuthorizationService`](../../../services/account-service/src/main/java/com/banking/platform/account/application/AccountAuthorizationService.java), and [`AccountEndpointIntegrationTests`](../../../services/account-service/src/test/java/com/banking/platform/account/web/AccountEndpointIntegrationTests.java).
- Retail transfer: [`TransferController`](../../../services/transfer-service/src/main/java/com/banking/platform/transfer/web/TransferController.java), [`ChannelAuthorizationService`](../../../services/transfer-service/src/main/java/com/banking/platform/transfer/application/ChannelAuthorizationService.java), and [`RetailTransferService`](../../../services/transfer-service/src/main/java/com/banking/platform/transfer/application/RetailTransferService.java).
- Notification ownership: [`NotificationInboxController`](../../../services/notification-service/src/main/java/com/banking/platform/notification/web/NotificationInboxController.java) and [`NotificationService`](../../../services/notification-service/src/main/java/com/banking/platform/notification/application/NotificationService.java).
- Corporate: [`OrganizationController`](../../../services/corporate-service/src/main/java/com/banking/platform/corporate/web/OrganizationController.java), [`MembershipController`](../../../services/corporate-service/src/main/java/com/banking/platform/corporate/web/MembershipController.java), [`ApprovalDecisionController`](../../../services/corporate-service/src/main/java/com/banking/platform/corporate/web/ApprovalDecisionController.java), and [`OrganizationAuthorizationService`](../../../services/corporate-service/src/main/java/com/banking/platform/corporate/application/OrganizationAuthorizationService.java).
- Identity, branch, audit, and reports: [`IdentityPrincipalController`](../../../services/identity-service/src/main/java/com/banking/platform/identity/web/IdentityPrincipalController.java), [`IdentitySecurityConfiguration`](../../../services/identity-service/src/main/java/com/banking/platform/identity/config/IdentitySecurityConfiguration.java), [`BranchController`](../../../services/branch-service/src/main/java/com/banking/platform/branch/web/BranchController.java), [`BranchAuthorizationService`](../../../services/branch-service/src/main/java/com/banking/platform/branch/application/BranchAuthorizationService.java), [`AuditController`](../../../services/audit-service/src/main/java/com/banking/platform/audit/web/AuditController.java), [`AuditAuthorizationService`](../../../services/audit-service/src/main/java/com/banking/platform/audit/application/AuditAuthorizationService.java), and [`ReportingController`](../../../services/reporting-service/src/main/java/com/banking/platform/reporting/web/ReportingController.java).
- Private provisioning and internal Ledger boundaries: [`ProvisioningController`](../../../services/identity-provisioner/src/main/java/com/banking/platform/identityprovisioner/web/ProvisioningController.java) and [`LedgerController`](../../../services/ledger-service/src/main/java/com/banking/platform/ledger/web/LedgerController.java).
- Teller absence check: searched service Java sources for employee/staff/teller assignment, cash/drawer, receipt, and history terms; no Teller cash/receipt controller or employee-to-branch API was found. This is a source-search result, not a claim about external deployments.

### Existing tests and documentation

- Existing backend tests explicitly cover Account ownership and denied cross-Party balance access (`AccountEndpointIntegrationTests.customerCannotReadAnotherPartysBalanceAndLedgerIsNotCalled`), Account exact-scope grants (`customerCanReadOnlyAnAccountGrantedByIdentityService`), transfer branch/identity grants (`ChannelAuthorizationServiceTests.outOfScopeBranchIsDenied`, `activeSelfTransferSubmitGrantIsAcceptedWithResourceScopedGrants`), user-scoped notification read (`NotificationRepositoryIntegrationTests.transferFailureEventCreatesOneRecipientScopedInboxItemAndReadIsScoped`), Branch scope (`BranchEndpointIntegrationTests.codeIsUniqueWithoutCaseSensitivityAndScopedReadHidesOtherBranches`), Party allowlisted directory access (`IdentityPrincipalEndpointIntegrationTests.userDirectoryRequiresReaderRoleAndReturnsOnlyExplicitlyAllowedParties`), organization-scoped approval policy (`OrganizationEndpointIntegrationTests.policyManagementRequiresOrganizationScopedPermission`), and private provisioning role assignment after approval (`ProvisioningEndpointIntegrationTests.assignsAccountAndBranchScopedGrantsOnlyAfterApproval`).
- Frontend tests are currently focused on internal transfer request validation/same-origin mutations and capability metadata/blocking. They do not constitute authenticated browser E2E or live Keycloak/backend integration tests.
- Each app exposes `test`, `lint`, `typecheck`, `build`, and `start` scripts; the frontend workspace provides per-app convenience scripts. See [`frontend/package.json`](../../../frontend/package.json) and each app's `package.json`.
- Existing feature contracts include [`Retail account list`](../../specs/retail-account-list/api-contract.md), [`Retail account balance`](../../specs/retail-account-balance/feature-spec.md), [`Corporate approval`](../../specs/corporate-approval/feature-spec.md), and [`Channels and operations`](../../specs/phase-7-channels-operations/feature-spec.md). They do not fully specify all three apps or Teller/Admin workflows.
- No source/runtime tests were run for T001. This is a documentation/source-verification deliverable; test execution is part of the relevant implementation task.

## 5. Updated task gates

| Task | Source-verified prerequisite or blocker |
|---|---|
| T002 | Remove and test absence of the Internet Banking JWT callback token/account logger before using real credentials; independently verify Keycloak realm configuration. |
| T007 | Dashboard may use account/notification summaries only; no recent transactions without a verified customer history contract. |
| T008 | Keep customer `SELF` ownership checks; account read returns posted balance only. |
| T009 | Required Idempotency-Key; preserve PROCESSING for ambiguous Ledger results; verify all required grants and reconciliation path. |
| T010 | Organization exact-ID read, membership management, and approval building blocks exist; current-user organization discovery and end-to-end authorization are missing/unverified. |
| T011 | Inbox is user-scoped with default limit 50; no public notification detail GET route. |
| T012 | No customer history list; do not substitute internal Ledger or unverified generic reporting. |
| T014 | Identity directory role is `core-banking-web:user-directory-reader` plus active Party scope; Admin-channel grant not verified. Provisioning stays private. |
| T015 | Provisioner role workflow is internal operator/approver; no public Admin role API. |
| T016 | Branch list is BRANCH-grant scoped; create requires service-specific catalog-admin; no update/delete operation. |
| T017 | Account reads are customer SELF scoped; block/unblock requires exact ACCOUNT manage grant; no Admin staff workflow verified. |
| T018 | Reporting API is not operational health aggregation. |
| T019 | Audit API exists but uses audit-specific claims; Admin grant, redaction, audit-of-audit, and pagination need verification. |
| T020 | Identity `/me` exposes user/Party/grants, not a confirmed employee/branch assignment profile. |
| T021 | Party API is exact-ID resource lookup, not staff customer search. |
| T022 | Account APIs do not authorize a Teller lookup by default. |
| T023–T024 | Retail transfer enum values are not teller cash contracts; no cash-drawer/posting API verified. |
| T025 | No receipt API/controller verified. |
| T026 | No Teller history API verified; transfer-by-ID and internal Ledger do not satisfy this route. |

## 6. Completion result

- Route count: **20/20** mapped to T007–T026.
- Existing API integrations: Account, retail internal Transfer, and Notification BFFs are source-visible; permissions and response handling are documented above.
- Admin/Teller capabilities: some domain APIs exist, but channel-specific scopes and workflows are not established; unsupported operations remain blocked.
- Live Keycloak provisioning, authenticated end-to-end calls, runtime API availability, and production configuration: **NOT VERIFIED**.
- Application code was not changed by T001.
