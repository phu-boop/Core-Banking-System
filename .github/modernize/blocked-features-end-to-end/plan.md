# Modernization Plan: End-to-End Implementation of Blocked Banking Features

**Project**: Core-Banking-System

## Technical Framework

- **Language**: Java and TypeScript/JavaScript
- **Backend Framework**: Spring Boot multi-module services
- **Frontend Framework**: Next.js (legacy `frontend/` plus Internet Banking, Admin, and Teller apps)
- **Build Tools**: Maven wrapper, npm workspaces
- **Database**: Source-controlled services and repositories; exact persistence details vary by service
- **Key Dependencies**: Spring Security/OAuth2, Auth.js/Keycloak, account, transfer, notification, corporate, identity, branch, audit, reporting, and ledger services

## Scope

This plan implements the source-verified blocked features across all repository frontends without changing application source code outside execution of this plan.

### Concrete blocked features

| Frontend | Feature | Evidence | Classification |
|---|---|---|---|
| Legacy | Customers | `frontend/src/lib/navigation.mjs` marks the route unavailable; sidebar renders `Sắp có` in `frontend/src/components/workspace-sidebar.tsx` | Intentional roadmap |
| Legacy | Approvals | No route and `available: false` navigation entry | Intentional roadmap |
| Legacy | Reports and audit | No route and `available: false` navigation entry | Intentional roadmap |
| Legacy | Dashboard activity and quick actions | `frontend/src/app/page.tsx` shows “CHƯA KẾT NỐI”, placeholder summaries, and disabled actions | Accidental-looking placeholder UI, but documented as pending integration rather than a working stub |
| Internet Banking | Corporate Banking | `frontend/apps/internet-banking/src/app/corporate/page.tsx`; organization/membership/approval APIs exist, but current-user organization discovery and complete transfer/approval journey do not | Partial backend / blocked roadmap |
| Internet Banking | Transaction history | `frontend/apps/internet-banking/src/app/transactions/page.tsx`; no customer-authorized history API; Ledger is internal | Missing backend capability |
| Admin | Users/directory | `frontend/apps/admin-portal/src/lib/capabilities.mjs`; directory API is tied to `core-banking-web` role and Party scope, not Admin channel | Partial backend / channel mapping missing |
| Admin | Roles and permissions | No public role-management API; private provisioning workflow exists | Protected operator workflow, intentionally blocked |
| Admin | Branches | Branch catalog exists but Admin role/scope and lifecycle policy are incomplete | Partial backend / not accidental |
| Admin | Accounts | Existing account APIs are customer-self/exact-account scoped; no staff workflow | Missing staff authorization/policy |
| Admin | Operations | Reporting API exists, but no operational health aggregation API | Missing backend capability |
| Admin | Audit | Audit search exists; Admin mapping, redaction, audit-of-audit and pagination need verification | Partial backend / verification required |
| Teller | Customers | No staff/branch-scoped customer search contract | Missing backend capability |
| Teller | Accounts | Account APIs are customer-self scoped; no Teller lookup contract | Missing staff authorization |
| Teller | Cash deposit | No Teller cash/drawer posting contract | Missing backend capability |
| Teller | Cash withdrawal | No available-funds, drawer, limits or withdrawal posting contract | Missing backend capability |
| Teller | Receipts | No receipt generation/retrieval contract | Missing backend capability |
| Teller | Transaction history | No Teller-scoped history or receipt-linked query contract | Missing backend capability |

The `BlockedFeature` pages in the three new frontends are intentional secure placeholders: they explain scope and backend prerequisites and do not call invented APIs. No source evidence supports classifying these pages as accidental stubs. Legacy “Sắp có” items are explicit roadmap placeholders, while its disabled dashboard actions are integration placeholders rather than confirmed missing routes.

## Architecture

The implementation must preserve channel separation and service authority:

- Auth.js Keycloak sessions remain server-side for browser-facing applications.
- Browser code must use same-origin BFF/API boundaries; access tokens and private provisioning endpoints must not be exposed to browser JavaScript.
- Account, Ledger, Transfer, Identity, Corporate, Branch, Audit, and Reporting services remain authoritative for ownership, grants, resource scope, posting status, and audit.
- Staff identity must be resolved to an explicit employee record and branch assignment. Frontend state must never infer employee or branch authorization.
- Teller cash operations must use dedicated commands and posting contracts rather than direct Ledger calls or retail transfer enum values.
- Admin role, grant, provisioning, and branch/account operations require channel-specific policy, maker-checker where required, immutable audit, and private operator boundaries.
- Corporate flows require organization discovery, membership/mandate verification, approval state, and authoritative transfer execution.
- Transaction history is owned by the transaction/service domain and must expose authorized pagination and status semantics; it must not be assembled from internal Ledger endpoints.

## Dependencies

1. Identity employee-to-branch binding and channel-specific OIDC clients/audiences.
2. Current-user organization/membership discovery for Corporate Banking.
3. Organization approval policy and transfer execution contract.
4. Customer transaction-history query contract.
5. Staff/branch-scoped customer and account lookup contracts.
6. Cash deposit/withdrawal, available-funds, drawer, idempotency, audit, and receipt contracts.
7. Teller transaction-history contract with branch/teller scope and pagination.
8. Admin permission/resource-scope, audit, branch, account, operations, and provisioning policies.
9. Live Keycloak realm and deployed API verification.

## Implementation Tasks

Detailed executable task records are in `.metadata/tasks.json`. The work proceeds in source-safe sequence: establish a frozen baseline, implement each frontend/backend capability group, run convergence integration verification, perform security remediation, and only then consider deployment.

## Risks

- `ProvisioningEndpointIntegrationTests.provisionDatabase` currently fails because it expected 10 provisioned users and found 13; identity-provisioning work is blocked until expected fixtures and behavior are reconciled.
- Live Keycloak clients, callbacks, roles, audiences, app secrets, and deployed API reachability are not verified.
- The full Maven reactor is not currently green from the existing provisioning test failure.
- Auth.js access-token refresh is not implemented.
- Ambiguous transfer outcomes must remain `PROCESSING` until reconciliation; timeout must never be presented as a confirmed failure.
- Account staff operations need exact resource scope and approval/audit policy.
- Teller PII, cash limits, maker-checker policy, drawer control, and receipt retention require approved domain contracts.
- Legacy and new frontend applications may be deployed as separate workloads and require independent OIDC and route configuration.

## Acceptance Tests

1. Every blocked route is replaced only after its backend contract, authorization policy, and UI behavior are implemented and tested.
2. Unauthenticated users cannot access any protected route or mutation BFF.
3. Cross-party, cross-branch, cross-account, and cross-organization access is denied server-side.
4. Teller cash operations cannot call Ledger directly or be posted twice when retried.
5. Ambiguous transfer outcomes remain pending rather than being reported failed or successful prematurely.
6. Corporate organization discovery, mandate, approval, and transfer execution form one authorized end-to-end flow.
7. Admin role/provisioning and audit operations remain private or protected by approved operator policy.
8. Customer history, Teller history, receipts, and notifications use authoritative paged APIs and mask or minimize PII.
9. Frontend builds, type checks, lint, unit tests, integration tests, and backend Maven tests pass for changed modules.
10. Live Keycloak and deployed API smoke checks are recorded only after realm and environment verification.

## Execution Readiness

**Status**: Ready

**Blocking decisions**:
- None. The plan does not require an Azure target, Java version upgrade, database choice, or deployment target. Environment setup defaults to existing/repository configuration with no new infrastructure provisioning. Integration testing uses mock mode because no external test environment or resource information was provided.

## Open Questions & Questionnaire

- [x] Q: Should the plan include environment/infrastructure provisioning? → A: No — use existing/repository configuration and no new infrastructure provisioning.
- [x] Q: Should the plan include integration testing? → A: Yes — Mock mode for external dependencies.
- [x] Q: Should the plan include security/CVE remediation? → A: Yes — default mandatory security scan and remediation task.
- [x] Q: Should the plan include deployment? → A: No — implementation and verification only; no Azure deployment requested.
