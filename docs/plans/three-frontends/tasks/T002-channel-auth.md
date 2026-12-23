# T002 — Verify independent channel authentication

**Plan item:** 1.2 · **Requirements:** REQ-002 · **Priority:** P1

## Objective
Verify and document Auth.js/Keycloak authentication, session, and logout behavior independently for Internet Banking, Admin Portal, and Teller Portal.

## T001 source-verified baseline
- The three apps use separate defaults (`core-banking-web`, `core-banking-admin`, `core-banking-teller`), PKCE/state/nonce, and distinct HTTP-only session cookie names.
- Actual Keycloak realm clients, callback/logout URLs, role mappings, audience, and deployed origins remain unverified.
- **Blocking finding:** Internet Banking `src/auth.ts` logs the complete JWT callback `token` and OAuth `account`; remove that logging and verify absence before real-user auth testing or deployment. See [T001 evidence](../BASELINE-VERIFICATION.md#3-authentication-and-immediate-security-gate).

## Sequence
1. Inspect each app's Auth.js provider, callbacks, login/logout actions, cookie name/options, route guards, and environment example.
2. Verify client type, issuer, callback/logout URLs, PKCE/confidential-client requirements, scopes, audience, and secret source with the actual deployment/realm owner.
3. Confirm access/refresh tokens stay server-side; never put tokens in localStorage, client props, logs, or browser-readable cookies.
4. Remove credential-bearing auth logging, then define expiry, reauthentication, unauthorized, forbidden, and callback-error behavior without leaking provider internals.
5. Add/update tests for per-app cookie isolation, protected pages, and safe auth failure handling.

## Acceptance
- Each channel has an independently configured session and exact callback/logout URLs documented.
- No credentials or token values are committed or printed.
- Missing Keycloak provisioning is reported as `NEEDS VERIFICATION`, not claimed complete.
- Auth tests and each app's lint/typecheck pass.
