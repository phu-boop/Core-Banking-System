# Core Banking frontend

Next.js + TypeScript workspace with Keycloak sign-in and server-side connections to Identity and Account Services. The customer account list is read-only; transaction, customer and approval data are not yet integrated.

## Run locally

```bash
cd frontend
npm install
cp .env.example .env.local
openssl rand -base64 32
# Put the generated value in AUTH_SECRET in .env.local
npm run dev
```

Start local Keycloak, Identity Service, Account Service, and their required databases first. The frontend client is `core-banking-web`; its local callback URL is `http://localhost:3000/api/auth/callback/keycloak`. The Keycloak realm import configures a public OIDC client with Standard Flow, PKCE (S256), no password grant, and `identity-service` plus `account-service` audiences in access tokens. If the realm already exists, create/update the client in Keycloak Admin Console: turn Client authentication off, enable Standard Flow, require S256 PKCE, set the exact redirect URI and web origin above, then add Audience mappers for both services to access tokens only. Realm import does not update an existing realm.

Identity Service uses `GET /v1/identity/me` to resolve the authenticated Keycloak `(issuer, subject)` to an active, pre-provisioned Core Banking identity. Keycloak login can therefore succeed while this API returns `403` for an unmapped or disabled user; the dashboard reports that state and does not invent a principal. This frontend does not provision users or grants.

The read-only `/admin/users` directory requires the `user-directory-reader` role on the `core-banking-web` Keycloak client and an explicit Party allowlist entry for the operator in Identity. It supports exact internal-user-ID searches and shows only mapping status, Party ID, and Role Assignment scope/validity data. Existing realms must be updated by an administrator; importing the realm JSON does not update an already-created realm. Allowlist grant/revoke management and audit-history reads are not part of this UI.

The customer `/accounts` page requests the same-origin `GET /api/accounts` route, which appears in browser DevTools. This Next.js route reads the session cookie server-side and proxies to Account Service with the access token; the browser never receives or forwards that token. Set `ACCOUNT_API_BASE_URL` to the Account Service base URL (local default `http://localhost:8085`). Account Service resolves the caller through Identity and returns only accounts owned by the resolved Party, with account numbers masked to their last four characters. The page shows an empty state only for a successful empty response; access and service errors are distinct and retryable when appropriate. No full account number, balance, or transaction data is exposed to browser-side code.

Open <http://localhost:3000> and sign in through Keycloak. The OAuth access token remains in Auth.js's encrypted, HTTP-only server session and is used only for server-to-server Identity and Account API requests. `AUTH_KEYCLOAK_ISSUER`, `IDENTITY_API_BASE_URL`, and `ACCOUNT_API_BASE_URL` must use HTTPS in production; HTTP is accepted only for local loopback development.

The overview's account summary, transaction and approval widgets remain placeholders; the detailed account list is available from the “Tài khoản” navigation. Other navigation items are intentionally unavailable until their screens and API contracts are implemented.

## Validate

```bash
npm test
npm run lint
npm run build
```

The UI tokens are based on `../skills/core-banking-frontend/references/design-system.md`.
