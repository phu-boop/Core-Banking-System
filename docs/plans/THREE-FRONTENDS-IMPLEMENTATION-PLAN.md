# Three Frontends Implementation Plan

**Status:** Implementation and local validation completed; production identity provisioning and authenticated integration remain NOT VERIFIED. See [implementation report](../reports/THREE-FRONTENDS-IMPLEMENTATION-REPORT.md).
**Scope:** Independent Internet Banking, Admin Portal, and Teller Portal applications in the existing frontend workspace. Backend behavior and API contracts remain unchanged.

## 1. Current architecture

- `frontend/` is one Next.js 16 App Router application with Auth.js v5, a Keycloak OIDC provider, server-side API handlers, and customer/operations UI mixed in the same navigation.
- `frontend/src/auth.ts` stores Keycloak access and ID tokens in the Auth.js encrypted JWT cookie; server handlers retrieve the access token using `getToken`. Browser calls use same-origin `/api/...` handlers. The existing session is JWT-based with a one-hour Auth.js max age; an upstream `401` is presented as a re-login action. There is no token-refresh implementation.
- Existing routes include `/`, `/accounts`, `/transfers/internal`, `/notifications`, `/admin/users`, and `/login`. Retail Account balance, internal Transfer, and Notification BFF routes are already present.
- The legacy application remains at `frontend/src/` until the replacement applications are independently verified. Nothing is deleted or redirected as part of this plan.
- There is no frontend monorepo workspace or shared UI package yet. The `frontend/package.json` owns the installed Next.js/React/Auth.js toolchain and Node test scripts.
- Security issue found during inspection: `frontend/src/app/page.tsx` logs the whole Auth.js JWT object. That object may include the access and ID tokens; the log is unnecessary and must be removed before reusing this route pattern.

## 2. Target architecture

```text
frontend/
  src/                         # legacy application; retained during migration
  apps/
    internet-banking/           # independent Next.js app, retail customer session/BFF
    admin-portal/               # independent Next.js app, staff session and blocked-capability UX
    teller-portal/              # independent Next.js app, teller session and blocked-workflow UX
  packages/
    ui/                         # channel shell, accessible primitives, shared design tokens
    api-contracts/              # validated public response/command types; no auth decisions
    auth-utils/                 # URL validation and exact Keycloak logout redirect helpers
```

Applications have independent App Router trees, layouts, navigation, Auth.js configurations, environment variables, build/test scripts, and deployment units. Shared packages are presentation/type utilities only. They do not authorize actions or replace owner-service checks. There is no new gateway. Internet Banking is a same-origin BFF; its browser never receives an upstream access token or internal service URL.

## 3. App boundaries and route map

### Internet Banking

| Route | Responsibility | Capability |
|---|---|---|
| `/login` | Start existing Keycloak Authorization Code + PKCE flow | Implemented |
| `/unauthorized`, `/forbidden` | Explicit session-expired and denied-access guidance | Implemented |
| `/` | Customer welcome, account count/posted-balance summary, unread-notification summary, links to supported journeys | Implement from Account and Notification APIs; no fake activity feed |
| `/accounts` | Customer-scoped accounts, status, posted Ledger balance, retry/error/empty states | Implemented from existing APIs |
| `/transfers/internal` | VND internal transfer form, review, submit with one idempotency key per unchanged payload, backend status and reconciliation | Implement from existing APIs |
| `/transfers/[transferId]` | Owner-only status lookup for a known retail transfer | Implement from existing API |
| `/notifications` | Inbox, unread count, mark-read action | Implement from existing API |
| `/notifications/[notificationId]` | Detail view for a notification returned by the inbox | Implement using inbox item data; no invented detail endpoint |
| `/transactions` | Transaction history | Explicitly unavailable until an authorized history API exists |
| `/corporate` | Corporate Banking | Not exposed as an actionable customer workflow until organization discovery/membership and a complete approved transfer journey are available |
| `/api/*` | Same-origin, no-store BFF routes for supported backend APIs | Server-only bearer forwarding; same-origin check on mutations |

### Admin Portal

| Route | Responsibility | State |
|---|---|---|
| `/` | Admin shell and capability status | Implement shell |
| `/users` | User directory/provisioning | Blocked: Identity directory is read-only, requires a `core-banking-web:user-directory-reader` client role and explicit Party allowlist; no Admin client permission model is implemented. Provisioning is private and must not be exposed to a browser. |
| `/roles` | Role/permission catalog and assignments | Blocked: no public administration API; assignments are controlled through private operator processes. |
| `/branches` | Branch operations | Blocked for mutations: Branch create requires a `branch-service:branch-catalog-admin` client role; no Admin-facing provisioning/audit workflow exists. Read visibility is grant-scoped and does not imply administration. |
| `/accounts` | Account operations | Blocked: customer account list is `SELF` scoped; account block/manage requires exact `account:manage ACCOUNT` grants and controlled operational procedures. |
| `/operations` | Monitoring | Blocked: no operator dashboard/health aggregation contract. |
| `/audit` | Audit search | Blocked for portal implementation: Audit has a search endpoint, but authorization still consumes legacy `audit_permissions`/`audit_grants`, with no verified Admin client/scope/audit UX policy. |

### Teller Portal

| Route | Responsibility | State |
|---|---|---|
| `/` | Teller shell and branch/workflow capability status | Implement shell |
| `/customers` | Customer lookup | Blocked: Party GET is self-only (`party:read SELF`); no staff/customer-search permission or scope contract. |
| `/accounts` | Branch-scoped account lookup | Blocked: account query is customer `SELF` scoped; no teller account-search API. |
| `/cash/deposit` | Cash deposit | Blocked: no teller command endpoint, employee identity/branch assignment contract, cash ledger contract, receipt, or teller audit flow. |
| `/cash/withdrawal` | Cash withdrawal | Blocked for the same missing controls; no financial form will be built. |
| `/receipts` | Teller receipt | Blocked: no receipt API or format contract. |
| `/history` | Teller operational history | Blocked: no teller transaction/history API. |

## 4. Backend capability inventory

Status definitions: **IMPLEMENTED IN BACKEND** means a real owner-service endpoint and relevant authorization exist; **PARTIALLY IMPLEMENTED** means only a subset exists; **NOT IMPLEMENTED** means no supporting API/workflow was found; **NEEDS VERIFICATION** means source does not establish deployed permission/configuration or runtime behavior.

| Feature | Classification | Evidence and frontend treatment |
|---|---|---|
| Customer account list | IMPLEMENTED IN BACKEND | Account `GET /v1/accounts`; Identity-backed `account:read SELF`, account owner is checked. |
| Account detail/status | IMPLEMENTED IN BACKEND | Account `GET /v1/accounts/{accountId}`; owner service checks current access. Show only where returned by real API. |
| Posted balance | IMPLEMENTED IN BACKEND | Account `GET /v1/accounts/{accountId}/balance`, authorized before Ledger call; render exactly as posted Ledger balance, never available balance. |
| Available balance/holds | NOT IMPLEMENTED | No available-balance contract. Never derive it from Ledger posted balance. |
| Retail internal transfer | IMPLEMENTED IN BACKEND | Transfer `POST /v1/transfers/internal`; requires Identity transfer submit, account scopes, processing branch scope, VND, Idempotency-Key. The branch ID is server configuration, never browser input. |
| Retail status/reconciliation | IMPLEMENTED IN BACKEND | Transfer `GET /v1/transfers/internal/{id}` and `POST .../{id}/reconcile`, submitter-only. Keep uncertain outcomes pending; do not convert timeout to failure. |
| Transaction history | NOT IMPLEMENTED | No authorized customer transaction-history endpoint. Ledger routes are internal service operations and are not a substitute. |
| Notification inbox/unread/mark-read | IMPLEMENTED IN BACKEND | Notification `GET /v1/notifications?limit=...` and `POST /v1/notifications/{id}/read`; service resolves current Identity user. Unread count is computed only over the returned inbox page and labeled accordingly. |
| Notification detail | PARTIALLY IMPLEMENTED | Inbox item includes resource/failure identifiers and timestamps; no standalone detail endpoint. Use returned inbox data only. |
| Corporate Organizations/Members/Mandates/Policies/Approvals | PARTIALLY IMPLEMENTED | Corporate controllers exist for these operations; Maker-Checker checks exist. No organization/membership discovery for the signed-in user and no complete Corporate Transfer approval/execution flow is established. Do not expose a workflow until these seams are verified end-to-end. |
| Admin user directory | PARTIALLY IMPLEMENTED | `GET /v1/identity/users` is read-only, protected by a `core-banking-web:user-directory-reader` client role and Party allowlist. It is not a general Admin directory or provisioning API. |
| Identity provisioning / role assignment | PARTIALLY IMPLEMENTED | Private `/internal/v1/provisioning/**` operator/approver API exists. It is not a browser API and remains out of the Admin Portal. |
| Branch catalog | PARTIALLY IMPLEMENTED | Branch GET/list grant visibility; create requires a separately provisioned Branch Service client role. No operator workflow is provisioned for an Admin app. |
| Account block/unblock | PARTIALLY IMPLEMENTED | Account routes require exact `account:manage ACCOUNT`; no approved staff UI/maker-checker operation contract is present. |
| Audit records | PARTIALLY IMPLEMENTED | Audit search endpoint exists, but its current legacy claim authorization and Admin role/scope are not verified. Do not call it from portal until an explicit policy is approved. |
| Teller identity/branch assignment | NOT IMPLEMENTED | ADR-014 says principal type and employee-to-branch data source are not established. Teller UI cannot infer an employee or branch from role labels. |
| Cash deposit/withdrawal/receipt | NOT IMPLEMENTED | No Teller-owned financial command, receipt, idempotency, or operational history API found. |
| Production OIDC clients, callbacks, roles, audiences and API reachability | NEEDS VERIFICATION | Local source/manifests cannot confirm Keycloak/runtime provisioning. |

## 5. Authentication and Keycloak

- Internet Banking reuses the existing Auth.js v5 Keycloak provider and client `core-banking-web`, Authorization Code + PKCE, state and nonce checks. It has an independent cookie/session because it runs as a separate origin/application.
- Admin and Teller each use their own Auth.js configuration and independent HTTP-only encrypted session cookie. They require separate public OIDC clients and role/audience configuration; no such portal clients were confirmed in repository configuration. No client secret is embedded. Portal sign-in can be configured only after the realm administrator provisions the client.
- Callback URI per application: `<APP_ORIGIN>/api/auth/callback/keycloak`; allowed post-logout URI: `<APP_ORIGIN>/login`; register the exact URI and origin in Keycloak. Existing Internet Banking local origin is `http://localhost:3000`; proposed local origins are Admin `http://localhost:3001` and Teller `http://localhost:3002`. Production hostnames are deployment decisions.
- Require HTTPS for issuer/app/API URLs outside local loopback development. Keep `AUTH_SECRET` and internal service URLs server-side; never send access/ID/refresh token to a Client Component, localStorage, URLs, logs, or analytics.
- Auth.js does not refresh the existing access token. A backend `401` must offer re-authentication without claiming success or retrying a financial command under a new idempotency key.
- Login authentication does not imply an active Identity mapping or permission. Each backend resource service remains the authorization authority.

## 6. Permission and resource-scope matrix

| Channel / action | Required backend check | Frontend behavior |
|---|---|---|
| Internet Banking account list/read | active Identity principal; `account:read SELF` for mapped Party; resource owner match | Render only returned accounts; a hidden route is never treated as authorization |
| Internet Banking balance | Account Service checks ownership before Ledger; Ledger call stays service-to-service | Display `postedBalance` and `asOf`; fail closed, no zero fallback |
| Internet Banking retail submit | `transfer:submit SELF`, exact source/destination `account:read` or `account:manage ACCOUNT`, exact processing `branch:read`/`branch:manage BRANCH` | Server supplies configured branch; client may select only eligible accounts; API response decides |
| Internet Banking status/reconcile | Transfer verifies active Identity and submitter ownership | Only show a transfer ID received from submit; unknown outcome remains pending |
| Internet Banking notifications | Notification resolves active Identity `userId`, reads only own inbox | Mark-read uses same-origin POST; unread badge is a display hint only |
| Admin actions | No general Admin grant model/API established; each available service uses its own role/scope | All unsupported actions are visibly blocked; no client-only role check |
| Teller actions | No employee/branch identity binding or teller resource scopes established | No cash command UI or fake API calls |
| Corporate approval | Corporate service checks organization-scoped grants, Membership, Mandate, maker/checker and approval state | Do not implement as part of retail flow until user-to-organization discovery and Transfer enforcement are verified |

## 7. Shared package and UI strategy

- `@corebank/ui`: shared CSS design tokens, ChannelShell, accessible buttons, panels, and status badges. Each channel supplies its own navigation and wording; no permissions are encoded in shared components.
- `@corebank/api-contracts`: TypeScript data shapes and runtime parsers for account, posted balance, retail transfer, and notification API responses. No API paths or backend endpoints are invented.
- `@corebank/auth-utils`: strict issuer/app URL validation and allowlisted Keycloak logout URL validation/building; it contains no tokens, client credentials, or authorization rules.
- Internet Banking owns retail-specific form, account summary/list, balance, notification, and transfer-status components. Admin/Teller own their capability cards and blocked-workflow states.
- Banking visual language: navy/teal surfaces, consistent spacing/type scale, strong contrast, clear status colors, VND formatting from decimal strings, responsive tables/cards, no fake metrics.
- Accessibility: semantic landmarks/headings, explicit form labels and instructions, keyboard-visible focus, status/error live regions, non-color status labels, sufficient contrast, and controls usable at narrow viewport widths.

## 8. Data fetching and error handling

- Server components enforce a valid Auth.js session before rendering private routes.
- Client Components call only same-origin BFF endpoints. BFF handlers retrieve the token server-side and call configured service URLs with `cache: "no-store"`/`redirect: "error"`, bounded timeout, strict request/response validation and `Cache-Control: private, no-store`.
- Reject cross-origin mutation requests. Validate UUIDs, amounts and Idempotency-Key. Preserve the same key for retries of the identical transfer payload; changed payload receives a new key. Never auto-submit a new transfer after timeout.
- Map `401`, `403`, `404`, `409`, insufficient-funds `422`, malformed response and `5xx` to distinct safe messages. No raw exception, token, service URL, customer PII or upstream body is exposed to the UI.
- Posted balances remain decimal strings; no JS floating-point conversion. Account/balance read failure is not zero. Notification unread is a count of the actual returned items only.
- Do not create a transaction history by querying Ledger or another service's tables.

## 9. Testing, build and deployment

- Preserve existing `frontend/` Node tests, ESLint, TypeScript strict check, and Next build as the compatibility baseline.
- Each app exposes independent `dev`, `build`, `start`, `lint`, `typecheck`, and `test` commands. Run the existing frontend suite plus each app's own Node unit suite, ESLint, `tsc --noEmit`, and production build after its phase.
- Unit tests cover transfer request shape/amount and same-origin mutation validation, API response parsing, URL/logout redirect rules, and Admin/Teller route capability classification. No mocked financial transaction is wired into production UI.
- Backend authorization and integration suites remain service-owned. Frontend tests do not claim to prove backend authorization.
- Browser verification should cover unauthenticated redirect/login and responsive layouts. Authenticated API E2E requires a provisioned test identity with the required Identity scopes and deployed services; absent such a setup, report it as NOT VERIFIED.
- Build/deploy each Next app as a separate workload with independent origin, environment, health checks, and release. Keep internal service URLs private. No gateway is introduced. Document exact callback/origin per environment.

## 10. Migration sequence

1. Inspect and record current contracts, preserve existing app and staged work.
2. Add npm workspaces plus shared design-token/UI and API-contract packages; preserve root `frontend` scripts.
3. Implement Internet Banking first, using currently implemented Account, Transfer and Notification APIs and existing OIDC integration. Keep the legacy app untouched/available except remove the sensitive token log.
4. Add Admin Portal shell, isolated auth configuration, route navigation and explicit blocked states. Do not expose Identity Provisioner endpoints.
5. Add Teller Portal shell, isolated auth configuration, route navigation and explicit blocked states. Do not add cash forms until backend contracts exist.
6. Run legacy and new app tests/builds, inspect diff and deployment docs. Do not switch production traffic or remove legacy routes in this task.

## 11. Risks and acceptance criteria

### Risks

- Separate Admin/Teller Keycloak clients and callback allowlists are not present/verified; app login is deployment-gated.
- Retail transfer eligibility depends on the configured processing branch and exact Identity resource grants. An arbitrary branch UUID from the browser is never trusted.
- Auth.js session currently has no refresh-token flow; access-token expiry requires explicit re-login.
- Corporate approval APIs exist, but organization discovery and the complete approval-to-transfer outcome are not verified as one customer workflow.
- Transaction history, teller cash, receipts, general user/role administration, and complete operational monitoring are absent or insufficiently authorized.

### Acceptance criteria

- Three independent Next.js app directories have distinct routes/layouts/navigation/auth configuration and independent commands.
- Shared packages contain presentation/design/type helpers only; no frontend component is an authorization boundary.
- Internet Banking loads actual customer accounts and posted Ledger balances; the label does not say "available"; missing balance is not shown as zero.
- Supported retail transfers require validation, a confirmation step, the backend Idempotency-Key contract, and explicit backend status/reconciliation. A downstream timeout is not shown as a definitive financial failure.
- Notifications load from the authenticated inbox, show unread count for returned items, mark-read through same-origin BFF, and use only inbox-returned detail fields.
- No invented transaction history, Corporate approval flow, Admin mutation, Teller cash operation, mock financial data, hardcoded credentials, browser bearer token, or API authorization shortcut.
- Admin/Teller missing capabilities are visibly marked BLOCKED and mapped to concrete backend requirements.
- Legacy frontend stays available; all legacy/new app checks run and pass before claiming completion.
- API deployment, Keycloak clients/redirects/permissions, and authenticated production behavior are clearly marked NOT VERIFIED unless runtime evidence exists.

## 12. Source evidence

- Existing Auth.js/Keycloak: `frontend/src/auth.ts:1-101`, callback `frontend/src/app/api/auth/[...nextauth]/route.ts:1-3`, logout `frontend/src/app/actions.ts:1-24`.
- Current customer routes/components: `frontend/src/app/page.tsx`, `accounts/page.tsx`, `accounts/account-list-client.tsx`, `transfers/internal/page.tsx`, `transfers/internal/transfer-form-client.tsx`, `notifications/page.tsx`, `notifications/notification-inbox.tsx`.
- Existing BFF: `frontend/src/app/api/accounts/route.ts`, `accounts/[accountId]/balance/route.ts`, `transfers/internal/route.ts`, transfer status/reconcile routes, notifications list/read routes.
- API contract and owner scope: `docs/api/API-CONTRACTS.md` sections Identity, Account, Transfer, Ledger, Notification; `docs/adr/ADR-003-multi-channel.md`, `ADR-013-identity-authoritative-user-authorization.md`, `ADR-014-role-permission-and-identity-grant-framework.md`.
- Security baseline: `docs/reports/SECURITY-HARDENING-REPORT.md`; deployment-specific Keycloak/client/assignment behavior remains NOT VERIFIED.
- Owner endpoints: `AccountController`, `TransferController`, `NotificationInboxController`, `IdentityPrincipalController`, `BranchController`, Corporate controllers, `LedgerController`, `PartyController`, and `AuditController` under `services/*-service/src/main/java/.../web`.
