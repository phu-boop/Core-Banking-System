# Research: Retail Customer Posted Account Balance

## Decision: Show posted Ledger balance only

- **Decision**: The customer account page displays the balance returned by Ledger for posted journal entries. It does not claim to show available funds and does not subtract or add pending/unresolved transfers.
- **Rationale**: Ledger is the accepted source of truth. The project has not defined holds, available-balance semantics, or the effect of `PROCESSING` transfers on spendable funds.
- **Alternatives considered**:
  - **Available balance**: Deferred because the business rules for holds, pending transfers, and unresolved outcomes are not defined.
  - **Balance hidden until an available-balance policy exists**: Rejected for the MVP because the user approved a useful, explicitly labelled posted-balance view.

## Existing implementation evidence

- The Account Service already resolves the caller's Identity principal and enforces the `account:read` `SELF` grant for account reads.
- The Ledger Service owns the existing internal per-account balance query and returns a `BigDecimal`, currency, and query timestamp.
- The existing customer account page is server-authenticated and uses a same-origin API proxy; account data is already loaded client-side without exposing the access token.
- The Account List contract intentionally excluded balances. This feature therefore adds a separate balance endpoint rather than silently changing the existing account-list response.

## Constraints

- The balance response must preserve decimal precision across Java and JavaScript. The Account API exposes the Ledger amount as a decimal string.
- The Account Service verifies account ownership before calling Ledger.
- The browser never calls Ledger directly. Ledger failures stay explicit and are never converted to zero.
- The existing Ledger URL is an internal endpoint. The implementation uses it server-to-server only; production service authentication/exposure remains a release-readiness concern.
