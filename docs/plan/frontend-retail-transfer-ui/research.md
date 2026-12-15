# Research — Retail Transfer UI

## Resolved decisions

1. **Scope is customer retail internal transfer.**
   - Existing backend endpoints are confirmed in `docs/api/API-CONTRACTS.md`.
   - Corporate, interbank, Teller, reversal, approval and transfer history remain out of scope.

2. **Use server-side Next.js API routes.**
   - The browser calls same-origin `/api/transfers/*` routes.
   - The server forwards the Auth.js access token and service URLs.
   - This follows the existing `/api/accounts` pattern and the account-list plan.

3. **Use account data only for own-Party selection.**
   - `/v1/accounts` is the confirmed customer-safe account list.
   - The UI filters for `ACTIVE` only in the selector but must not treat the filter as authorization.
   - Account, branch and transfer ownership remain enforced by backend services.

4. **Do not show a balance.**
   - The Ledger balance endpoint exists as an internal capability, not an approved customer UI response.
   - Insufficient funds must be reported by submit/reconciliation behavior, not inferred in the browser.

5. **Processing branch is a server configuration in the local MVP.**
   - The transfer request requires `processingBranchId`, but no customer-safe branch-mapping API or UI-approved selection flow exists.
   - The frontend must hold the branch ID server-side in local configuration.
   - Production rollout remains gated until branch ownership/mapping is specified.

6. **No false terminal status.**
   - `PROCESSING` remains unresolved.
   - `SETTLED` is rendered only from a backend response.
   - Ledger timeout, unavailable lookup and not-found reconcile outcomes do not become customer-confirmed failure.

7. **Current Transfer failure detail is limited.**
   - `RetailTransferService.submit` catches runtime Ledger errors and returns a `FAILED` retail record without a failure-reason field. The UI can show a generic confirmed non-completion but cannot truthfully identify insufficient funds from that response alone.
   - The UI maps HTTP `422` to insufficient funds only if a future/current gateway path actually returns that explicit status. Adding durable Transfer failure codes is a separate backend contract change.

## Open runtime prerequisites

| Item | Required state |
|---|---|
| Customer grant | Active `transfer:submit` grant with `SELF` scope; publication/assignment separate from UI |
| Account audience | Keycloak access token includes account and identity audiences for the existing account path |
| Transfer branch scope | User has approved account/branch scope required by `ChannelAuthorizationService` |
| Processing branch | One approved UUID configured in server environment for local E2E |
| Local retail fixture | Fixed demo Party/account state used only for local verification |

## Alternatives considered

- **Browser-supplied processingBranchId:** rejected because branch context must be authorization-bearing, not browser-authoritative.
- **Cross-party destination entry:** rejected because no approved beneficiary-owner API is implemented.
- **Client-calculated insufficient funds:** rejected because Ledger is the balance authority.
- **Polling without reconcile:** rejected because no UI should infer settlement from elapsed time.
- **Optimistic success:** rejected because it would violate the repository's ambiguous-outcome and audit rules.

