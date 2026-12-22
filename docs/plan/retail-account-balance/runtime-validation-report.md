# Runtime Validation Report

**Generated**: 2026-12-21  
**Target**: Retail customer posted account balance

## Summary

| Step | Status | Exit Code | Details |
|---|---|---:|---|
| Account Service integration | PASS | 0 | 34 tests, PostgreSQL Testcontainers; ownership, exact decimal, failure, and missing-token behavior |
| Ledger Service integration | PASS | 0 | 8 tests, PostgreSQL Testcontainers; persisted posted entries and zero balance |
| Frontend tests | PASS | 0 | 50 tests; decimal precision, zero, malformed data, proxy status, and token isolation |
| Frontend lint | PASS | 0 | `cd frontend && npm run lint` |
| Frontend production build | PASS | 0 | Built with temporary HTTPS loopback auth URLs; no repository secret/config changed |
| Authenticated browser E2E | UNVERIFIED | n/a | No authenticated test identity/session was available; `curl http://localhost:3000/accounts` returned `307` to login |

**Overall**: NEEDS_SIGNOFF — service, API proxy, build, and frontend checks pass; the authenticated browser journey still needs a customer test session.

## Environment

- Docker: AVAILABLE; Testcontainers started PostgreSQL for both Java modules.
- Node.js: AVAILABLE, `v20.20.2`.
- Playwright: No project E2E suite or Playwright dependency was found. Browser E2E was not run because no authenticated test session was available.
- Cross-service behavior: Account tests stub the Ledger HTTP boundary; Ledger persistence tests separately verify posted and zero balances.

## Issues Found

| # | Severity | Description | Follow-up |
|---|---|---|---|
| 1 | Medium | Authenticated account-page display and retry were not exercised in a browser. | Run the account balance flow in the user's authenticated local browser session. |
| 2 | High before production | Existing Ledger `/internal` endpoints do not authenticate service callers in code. | Keep Ledger network-internal and complete service authentication/exposure review at the Phase 8 security/release gate. |
