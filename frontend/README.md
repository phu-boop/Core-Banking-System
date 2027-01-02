# Core Banking frontend

Next.js + TypeScript monorepo workspace containing the three channel portals under `frontend/apps/` and shared packages under `frontend/packages/` (the legacy root `src/` app is retained for backward compatibility):

- **`apps/internet-banking` (`:3000`)** — Customer portal (`core-banking-web`): accounts, posted balances, self-service account opening, retail internal transfers, P2P transfers, scheduled transfers (CRUD), beneficiaries, corporate maker-checker/organization workspace, transaction history, notifications inbox (with live unread badge refresh), and profile.
- **`apps/admin-portal` (`:3001`)** — Operations & Admin portal (`core-banking-admin`): IAM user provisioning approvals/operations, users/roles, branches, accounts/approvals/lifecycle/emergency block, ledger lookup, transfer limits & fees (`/limits` + audit), corporate approvals/organizations, cash approvals, payments, reports exports, notifications (manual send + staff inbox), audit, and API docs hub. (Phase 8 outbox backlog / dead-letter operations remain delegated separately.)
- **`apps/teller-portal` (`:3002`)** — Branch Teller portal (`core-banking-teller`): customer lookup & duplicate soft-match check, account open/lifecycle/list, cash deposit/withdrawal/drawer, receipts, history, user provisioning requests, and staff inbox.

All three portals use Auth.js v5 with Keycloak OIDC (Authorization Code + PKCE S256), distinct HTTP-only session cookies, automatic Keycloak access-token refresh (`@corebank/auth-utils/keycloak-refresh`), `RefreshAccessTokenError` redirect handling (including `/login` loop prevention), and server-side same-origin BFF routes that never expose bearer tokens to browser JavaScript.

> [!NOTE]
> The detailed setup notes below originally documented the retained legacy root app (`src/`). For current per-app scripts, run `npm run dev:internet-banking`, `npm run dev:admin-portal`, `npm run dev:teller-portal`, and the matching `build:*` / `typecheck:*` scripts.

## Run locally

```bash
cd frontend
npm install
cp .env.example .env.local
openssl rand -base64 32
# Put the generated value in AUTH_SECRET in .env.local
npm run dev
```

Start local Keycloak, Identity Service, Account Service, Transfer Service, Ledger Service, and their required databases first. The frontend client is `core-banking-web`; its local callback URL is `http://localhost:3000/api/auth/callback/keycloak` and its post-logout redirect URI is `http://localhost:3000/login`. The Keycloak realm import configures a public OIDC client with Standard Flow, PKCE (S256), no password grant, and `identity-service`, `account-service`, and `transfer-service` audiences in access tokens. If the realm already exists, create/update the client in Keycloak Admin Console: turn Client authentication off, enable Standard Flow, require S256 PKCE, set the exact redirect URI and web origin above, add `http://localhost:3000/login` to Valid post logout redirect URIs, then add Audience mappers for all three services to access tokens only. Realm import does not update an existing realm.

Identity Service uses `GET /v1/identity/me` to resolve the authenticated Keycloak `(issuer, subject)` to an active, pre-provisioned Core Banking identity. Keycloak login can therefore succeed while this API returns `403` for an unmapped or disabled user; the dashboard reports that state and does not invent a principal. This frontend does not provision users or grants.

The read-only `/admin/users` directory requires the `user-directory-reader` role on the `core-banking-web` Keycloak client and an explicit Party allowlist entry for the operator in Identity. It supports exact internal-user-ID searches and shows only mapping status, Party ID, and Role Assignment scope/validity data. Existing realms must be updated by an administrator; importing the realm JSON does not update an already-created realm. Allowlist grant/revoke management and audit-history reads are not part of this UI.

The customer `/accounts` page requests the same-origin `GET /api/accounts` route, which appears in browser DevTools. This Next.js route reads the session cookie server-side and proxies to Account Service with the access token; the browser never receives or forwards that token. Set `ACCOUNT_API_BASE_URL` to the Account Service base URL (local default `http://localhost:8085`). Account Service resolves the caller through Identity and returns only accounts owned by the resolved Party, with account numbers masked to their last four characters. The page shows an empty state only for a successful empty response; access and service errors are distinct and retryable when appropriate. No full account number, balance, or transaction data is exposed to browser-side code.

The customer `/transfers/internal` page uses same-origin Next.js routes for `POST /api/transfers/internal`, `GET /api/transfers/internal/{transferId}`, and `POST /api/transfers/internal/{transferId}/reconcile`. The server forwards the session token to Transfer Service; no browser code calls Transfer, Identity, Account or Ledger directly. Configure `TRANSFER_API_BASE_URL` and `TRANSFER_PROCESSING_BRANCH_ID` in the frontend server environment (local default `TRANSFER_API_BASE_URL=http://localhost:8091`, matching `transfer-service`). The branch value must be a real processing-branch UUID the user is authorized to use; do not copy a made-up ID or expose it to browser code. Transfer Service still enforces Identity, account and branch authorization.

The form only offers ACTIVE VND accounts returned by the authenticated customer's Account API. It requires review and confirmation, sends a stable `Idempotency-Key`, and shows `PROCESSING` as unresolved until a backend status check confirms the result. It does not show a balance, fee, beneficiary outside the customer's Party, or fabricated receipt. The current Transfer response does not return a specific failure reason for a Ledger rejection; such a returned `FAILED` state is therefore displayed generically. A direct `422` response is mapped to insufficient funds when the API returns one.

Open <http://localhost:3000> and sign in through Keycloak. OAuth tokens remain in Auth.js's encrypted, HTTP-only server session; the access token is used only for server-to-server Identity, Account and Transfer API requests, while the ID token is used as the Keycloak logout hint. The logout action clears the local Auth.js session and ends the Keycloak SSO session before returning to `/login`. `AUTH_KEYCLOAK_ISSUER`, `IDENTITY_API_BASE_URL`, `ACCOUNT_API_BASE_URL`, and `TRANSFER_API_BASE_URL` must use HTTPS in production; HTTP is accepted only for local loopback development.

The overview links only to verified legacy routes: account list, retail internal transfer, and notifications. It does not fabricate account summaries or transaction history. Corporate and interbank transfers, transaction history, customer onboarding and approvals remain unavailable.

## Validate

```bash
npm test
npm run lint
npm run build
```

The UI tokens are based on `../skills/core-banking-frontend/references/design-system.md`.
