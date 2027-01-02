# Three Frontends Implementation Report

> [!NOTE]
> **Historical baseline notice (updated after P1 frontend remediation):** Sections 1–11 below capture the initial three-portal scaffold snapshot. Current state supersedes the original blockers:
> - **All three portals** (`internet-banking`, `admin-portal`, `teller-portal`) now integrate with their backend services via same-origin BFF routes, including transaction history (with incoming/outgoing P2P), P2P transfers, scheduled transfers CRUD, beneficiaries, corporate maker-checker/organization workflows, account opening/lifecycle, cash workflows, limits & fee engine + audit, reports exports, notifications inbox, and staff inbox. (Phase 8 outbox/dead-letter, K8s manifests, and CI are out of scope here.)
> - **Auth.js Keycloak token refresh** is implemented across **all three portals** (`@corebank/auth-utils/keycloak-refresh`), including `RefreshAccessTokenError` redirect handling and `/login` redirect-loop prevention.
> - **Transfer idempotency-key recovery across page reloads** is implemented via `sessionStorage` in `retail-transfer-form.tsx`, `p2p-transfer-form.tsx`, and `corporate-transfer-workspace.tsx`.
> - **Unread notification badge** refreshes immediately after `markRead` via `corebank:notifications-updated` in `internet-banking`, and `notification-inbox.tsx` maps `templateCode` dynamically.
> - **Dependency audit:** `npm --prefix frontend audit --omit=dev` currently reports **0 vulnerabilities**.
> - **Frontend unit tests:** `npm --prefix frontend test` passes **167/167**.
> - Remaining runtime/deployment items: filling the 3 blank secrets in `services/cash-service/.env` (`:8094`), syncing `deploy/local/keycloak/realm-core-banking.json` into live Keycloak, granting `transfer-policy:manage` in Identity DB for `/limits` updates, and implementing the `@Scheduled` runner for `V10` scheduled transfers.

**Status (initial snapshot):** Implemented and locally verified. Keycloak client provisioning and authenticated integration with deployed banking services remain **NOT VERIFIED** in that initial snapshot.
**Scope:** Independent Internet Banking, Admin Portal, and Teller Portal applications. No backend services, API contracts, database schemas, or production data were changed.

## 1. Executive summary

- Added three independent Next.js applications under `frontend/apps/` with distinct app routes, layouts, navigation, OIDC configuration, cookie names, and per-app commands.
- Added shared UI, API contract, and auth utility workspace packages.
- Internet Banking integrates only with existing Account, Transfer, and Notification APIs through server-side same-origin BFF routes. It renders posted balance as posted (not available), reuses the backend transfer idempotency contract, and shows explicit transfer states.
- Admin Portal and Teller Portal are authenticated shells with route-specific capability explanations. Unsupported administrative actions and teller financial operations are blocked; neither app calls an invented backend endpoint.
- Kept the legacy frontend in place. Removed its Auth.js JWT debug log because the object could contain access and ID tokens.
- All three new applications and the legacy frontend production-build. Workspace tests, lint, and TypeScript checks pass. Runtime smoke checks covered unauthenticated access only.

## 2. Architecture implemented

```text
frontend/
  src/                          # retained legacy Next.js application
  apps/
    internet-banking/           # customer OIDC session, BFF, retail UI
    admin-portal/               # independent staff shell; unsupported capabilities blocked
    teller-portal/              # independent staff shell; teller workflows blocked
  packages/
    ui/                         # shared shell, blocked-feature UI, status badges and design tokens
    api-contracts/              # runtime response parsers and public data types
    auth-utils/                 # secure URL and Keycloak logout URL helpers
```

Each app has its own App Router tree and runs independently (Internet Banking port 3000, Admin Portal 3001, Teller Portal 3002 in local development). Workspace dependencies and the lockfile are shared at the monorepo frontend root; the deployed apps remain separate workloads.

Shared UI packages do not make authorization decisions. Backend services remain authoritative for user identity, ownership, permissions, and resource scope.

## 3. Application routes and capabilities

### Internet Banking

| Route | Implementation |
|---|---|
| `/login` | Auth.js Keycloak sign-in using the existing Internet Banking OIDC client |
| `/unauthorized`, `/forbidden` | Explicit session-expired and denied-access pages with next actions |
| `/` | Customer greeting, account summary/posted balances, and notification summary |
| `/accounts` | Customer account list, status, posted Ledger balance, and loading/error/empty states |
| `/transfers/internal` | VND internal transfer entry, validation, review, submit, and backend status/reconciliation |
| `/transfers/[transferId]` | Status lookup for a known transfer |
| `/corporate` | Detailed blocked corporate workspace for organization context, transfers, approvals, and decision history |
| `/notifications` | Inbox, unread count for the returned page, and mark-read |
| `/notifications/[notificationId]` | Detail using inbox-returned data only |
| `/transactions` | Detailed blocked history view describing filters, list, and detail contract; no authorized history API was found |
| `/api/accounts`, `/api/accounts/[accountId]/balance` | Same-origin, server-side Account BFF |
| `/api/transfers/internal`, `/api/transfers/internal/[transferId]`, `/api/transfers/internal/[transferId]/reconcile` | Same-origin, server-side retail Transfer BFF |
| `/api/notifications`, `/api/notifications/[notificationId]/read` | Same-origin, server-side Notification BFF |

Upstream access tokens are read from the server-side Auth.js session and are not sent to browser JavaScript. BFF requests are `no-store`, use bounded timeouts, validate API responses, reject unsafe mutations, and do not expose upstream response bodies. Transfer amounts remain decimal strings; a timeout/unavailable result is not presented as a definitive failed transfer. The browser-supplied branch scope is rejected; the BFF supplies the configured processing branch.

### Admin Portal

| Route | State |
|---|---|
| `/` | Admin-specific overview and capability status |
| `/unauthorized`, `/forbidden` | Independent session/access guidance pages |
| `/users` | Partial backend capability; blocked for this portal until a distinct Admin client, Party scope, and audit policy are provisioned |
| `/roles` | Blocked; role assignment remains a private operator workflow |
| `/branches` | Blocked pending Admin role/scope and audited operation policy |
| `/accounts` | Blocked pending staff authorization, exact resource scope, and operational/maker-checker policy |
| `/operations` | Blocked; no operator health aggregation API found |
| `/audit` | Needs verification; existing search authorization uses legacy claims and no Admin policy was verified |

Every Admin sidebar capability has a dedicated detail page with its own status, current blocker, planned screen sections, and backend prerequisites. The app does not expose private Identity Provisioner endpoints or make client-side role checks a security boundary.

### Teller Portal

| Route | State |
|---|---|
| `/` | Teller-specific overview; branch context is explicitly unverified |
| `/unauthorized`, `/forbidden` | Independent session/access guidance pages |
| `/customers` | Blocked; no staff/branch-scoped customer lookup contract |
| `/accounts` | Blocked; existing Account access is customer-self scoped |
| `/cash/deposit` | Blocked; no verified teller cash posting contract |
| `/cash/withdrawal` | Blocked; no verified withdrawal, cash-drawer, and authorization contract |
| `/receipts` | Blocked; no receipt contract |
| `/history` | Blocked; no authorized teller transaction-history API |

Every Teller sidebar capability has a dedicated detail page with its planned lookup/operation sections, branch and employee authorization gates, and explicit BLOCKED state. These pages contain no fake cash form, mock transaction data, or Ledger-internal API call.

## 4. Authentication and authorization decisions

- All three apps use Auth.js v5 with Keycloak OIDC Authorization Code + PKCE, state, and nonce checks. Auth.js owns HTTP-only encrypted JWT session cookies; each channel has a distinct cookie name to avoid collisions when apps share a parent domain.
- Internet Banking uses the existing `core-banking-web` client. Admin and Teller use proposed public client IDs `core-banking-admin` and `core-banking-teller`; these clients and their roles/audiences were not verified in the realm and must be provisioned before sign-in can work.
- Each app expects its own `AUTH_SECRET`, `AUTH_URL`, `AUTH_KEYCLOAK_ID`, and `AUTH_KEYCLOAK_ISSUER`. Example files contain no credentials. Exact callback path is `/api/auth/callback/keycloak`; allowed post-logout path is `/login` on the same app origin.
- ID/access tokens are only consumed server-side. The legacy log that printed the Auth.js JWT object was removed.
- Internet Banking calls only documented Account, Transfer, and Notification APIs. Admin/Teller do not call backend APIs until the missing permission/resource-scope contracts are established.
- Frontend navigation visibility is not authorization. Services must continue to enforce identity and resource scopes independently.

## 5. Backend capability classification

| Feature | Classification | Treatment |
|---|---|---|
| Customer account list and details | IMPLEMENTED IN BACKEND | Integrated using Account API |
| Posted balance | IMPLEMENTED IN BACKEND | Integrated; explicitly not labeled available balance |
| Available balance/holds | NOT IMPLEMENTED | Not displayed or derived |
| Retail internal transfer | IMPLEMENTED IN BACKEND | Integrated with configured branch and Idempotency-Key |
| Transfer status/reconciliation | IMPLEMENTED IN BACKEND | Integrated; pending outcomes remain pending |
| Customer transaction history | NOT IMPLEMENTED | Blocked; no Ledger substitution |
| Notification inbox/mark-read | IMPLEMENTED IN BACKEND | Integrated; unread count scoped to response page |
| Notification standalone detail | PARTIALLY IMPLEMENTED | Uses returned inbox item only |
| Corporate approval journey | PARTIALLY IMPLEMENTED | Blocked pending organization discovery and end-to-end transfer verification |
| Admin directory/provisioning | PARTIALLY IMPLEMENTED | Directory is limited; provisioning remains private |
| Admin role/branch/account/operations | PARTIALLY IMPLEMENTED or NEEDS VERIFICATION | Portal shell only; no unsupported operation is invoked |
| Teller identity/branch assignment | NOT IMPLEMENTED | No branch or employee context is inferred |
| Teller cash deposit/withdrawal/receipt/history | NOT IMPLEMENTED | Workflows are blocked |
| Production OIDC clients, callbacks, roles, audiences, and deployed API reachability | NEEDS VERIFICATION | Requires realm/deployment evidence |

## 6. Shared packages and build commands

- `@corebank/ui`: responsive channel shell, common visual tokens, blocked-feature presentation, and status badges.
- `@corebank/api-contracts`: runtime parsers and TypeScript contracts for account summaries, posted balances, retail transfers, and notifications.
- `@corebank/auth-utils`: URL policy and exact Keycloak logout redirect construction/validation.
- Each app has `dev`, `build`, `start`, `lint`, `typecheck`, and `test` scripts, plus root convenience scripts such as `build:internet-banking` and `typecheck:teller-portal`.
- The legacy `frontend/` TypeScript project excludes the new `apps/` and `packages/` trees so it remains an independently typechecked Next.js application.

## 7. Tests and build results

| Validation | Result |
|---|---|
| Internet Banking ESLint | PASS |
| Internet Banking TypeScript check | PASS |
| Internet Banking focused tests | PASS, 2 tests |
| Admin Portal ESLint | PASS |
| Admin Portal TypeScript check | PASS |
| Admin Portal capability tests | PASS, 2 tests |
| Teller Portal ESLint | PASS |
| Teller Portal TypeScript check | PASS |
| Teller Portal capability tests | PASS, 2 tests |
| API contracts package tests | PASS, 3 tests |
| Auth utilities package tests | PASS, 5 tests |
| Complete frontend `npm test` suite | PASS, 64 tests |
| Root frontend ESLint | PASS |
| Legacy frontend TypeScript check | PASS |
| Internet Banking production build | PASS |
| Admin Portal production build | PASS |
| Teller Portal production build | PASS |
| Legacy frontend production build | PASS |
| `git diff --check` | PASS |

Production builds used local-only placeholder Auth.js configuration and HTTPS loopback URLs to exercise production URL policy. This is build-time validation only; it is not evidence that a Keycloak realm or deployed service is reachable.

## 8. Runtime smoke checks

Unauthenticated local smoke results:

| App | Probe | Result |
|---|---|---|
| Internet Banking | `GET /` redirects to `/login` | PASS, 307 |
| Internet Banking | `GET /login` | PASS, 200 |
| Internet Banking | `GET /unauthorized` and `/forbidden` | PASS, 200 each |
| Internet Banking | `GET /api/accounts` without session | PASS, 401 |
| Admin Portal | `GET /` redirects to `/login` | PASS, 307 |
| Admin Portal | `GET /login` | PASS, 200 |
| Admin Portal | `GET /unauthorized` and `/forbidden` | PASS, 200 each |
| Admin Portal | `GET /roles` without session | PASS, 307 |
| Teller Portal | `GET /` redirects to `/login` | PASS, 307 |
| Teller Portal | `GET /login` | PASS, 200 |
| Teller Portal | `GET /unauthorized` and `/forbidden` | PASS, 200 each |
| Teller Portal | `GET /cash/deposit` without session | PASS, 307 |

No screenshots were captured; verification used HTTP runtime probes. No authenticated browser session, live Keycloak callback, downstream API call, permission-denial case against a running backend, or authenticated banking E2E was available. Those items are **NOT VERIFIED**.

## 9. Files changed and diff summary

- Added the three app trees, shared packages, capability registries/tests, `.env.example` templates, and independent app configuration.
- Updated the frontend workspace manifest and lockfile, workspace scripts, nested Next.js build-output ignores, root lint ignores, and legacy TypeScript exclusions.
- Updated the legacy landing route only to remove token-bearing debug output.
- Added/updated the implementation plan and this report.
- No backend source, API contract, database migration, production data, or Git commit was changed.

## 10. Remaining risks and deployment work

1. **NOT VERIFIED:** Provision Admin/Teller Keycloak clients, exact callback/logout URLs, audiences, staff roles, and app-specific session secrets in each target environment.
2. **NOT VERIFIED:** Confirm that the provisioned Internet Banking client and deployed Account/Transfer/Notification services accept the existing scopes and return the validated response shapes.
3. **Backend prerequisite:** Establish employee identity and employee-to-branch assignment, followed by branch-scoped customer/account lookup before Teller workflows can be enabled.
4. **Backend prerequisite:** Define cash deposit/withdrawal posting, available-funds policy, idempotency retention, audit, maker-checker (where required), and receipt contracts before implementing Teller financial actions.
5. **Backend prerequisite:** Define Admin permission/resource-scope and audit policy; keep provisioning endpoints private until an approved operator workflow exists.
6. **Backend prerequisite:** Provide an authorized customer/teller transaction-history API and Corporate organization/membership discovery with a verified approval-to-transfer journey.
7. **Operational limitation:** Auth.js access-token refresh is not implemented. Expired upstream authorization requires re-authentication; live refresh behavior remains deployment-dependent.
8. **Operational limitation:** Transfer idempotency key reuse is maintained for the unchanged payload during the active form session. Cross-reload recovery for an unknown transfer outcome is not implemented or verified; customers must not submit a different transaction to work around an uncertain result.
9. `npm install` reported two dependency advisories (one low, one critical); this task did not perform a dependency audit or upgrades. Triage separately against the dependency advisory details.

## 11. Recommended next phase

Prioritize backend identity/branch binding and a secure Teller read/search contract, then specify cash operations with posting/idempotency/audit/receipt requirements before any teller financial UI. In parallel, provision dedicated Admin/Teller OIDC clients and define Admin-specific scopes. Keep transaction history, Corporate, Admin operations, and Teller cash workflows blocked until their contracts and authorization tests are available.
