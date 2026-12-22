# Checkpoints: Retail Customer Posted Account Balance

## 1. Plan approved

- User selected **posted Ledger balance only**, not available balance.
- Baselines: Account Service 27/27, Ledger Service 7/7, frontend 46/46.
- Docker and Node.js are available.
- The existing Ledger internal balance route is the source; Account Service must enforce the customer's account scope first.
- No source code has been changed at this checkpoint.

## 2. API complete

- Added `GET /v1/accounts/{accountId}/balance`, guarded by the existing Identity-resolved `account:read SELF` authorization before calling Ledger.
- Added a server-side Ledger reader with URL validation, request timeouts, response validation, exact decimal serialization, and explicit `503` behavior.
- Account Service tests pass: 34 total, including owned account, cross-Party denial/no Ledger call, upstream failure, and missing bearer token.
- Ledger tests pass: 8 total, including a persisted posted-entry balance and a zero balance.

## 3. UI complete

- Added same-origin `GET /api/accounts/{accountId}/balance`; browser requests do not contain bearer tokens.
- The account table now displays posted Ledger balance, currency, and `asOf`; failures are per-account and retryable.
- Frontend tests pass: 50; lint and production build pass.
- Updated the account API contract and local/Kubernetes Ledger URL configuration.

## 4. Verified

- `./mvnw -q -f services/account-service/pom.xml test`: PASS, 34 tests.
- `./mvnw -f services/ledger-service/pom.xml test`: PASS, 8 tests.
- `cd frontend && npm test`: PASS, 50 tests.
- `cd frontend && npm run lint`: PASS.
- `cd frontend && AUTH_KEYCLOAK_ISSUER=https://localhost:8180/realms/core-banking AUTH_URL=https://localhost:3000 AUTH_SECRET=build-only-placeholder npm run build`: PASS.
- `git diff --check`: PASS.
- Browser E2E is not verified: `curl http://localhost:3000/accounts` returned 307 to login; no authenticated test identity/session was available.
- Production readiness caveat remains: Ledger's existing `/internal` endpoint is not service-authenticated in code; keep it network-internal and complete the Phase 8 security/release review.
