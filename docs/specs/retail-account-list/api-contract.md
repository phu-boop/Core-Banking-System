# Retail Customer Account List — API Contract

**Status**: Implemented
**Scope**: Read-only list of the authenticated retail customer's own accounts.

## Contract

### `GET /v1/accounts`

Returns all accounts owned by the Party resolved from the authenticated user's active Identity mapping.

- **Authentication**: Bearer access token valid for Account Service and Identity Service.
- **Authorization**: Account Service resolves the caller through `GET /v1/identity/me`. The resolved principal must have an `account:read` grant with `scopeType=SELF` and `scopeId` equal to the resolved `partyId`.
- **Scope**: The service derives `partyId` from the trusted Identity response. The endpoint accepts no `partyId` query parameter or request body.
- **Success**: `200 OK`, including when the customer owns no accounts.
- **Empty result**: `accounts` is an empty array; this is distinct from authorization or dependency failure.
- **Forbidden**: `403 Forbidden` when the mapping is inactive/missing, the principal has no Party, or the required self-read grant is absent.
- **Dependency failure**: Return a non-success response when Identity cannot be reached or returns an invalid response. Never substitute an empty list or a caller-provided Party ID.
- **Account state**: Include all accounts owned by the Party, including blocked/inactive accounts, with their actual status.
- **Excluded data**: No balance, transaction history, credentials, or accounts owned by another Party.
- **Pagination**: Not included in this initial contract. Revisit if product limits or observed account counts require it.

### Response shape

```json
{
  "accounts": [
    {
      "accountId": "uuid",
      "maskedAccountNumber": "****1234",
      "accountType": "PAYMENT",
      "currency": "VND",
      "status": "ACTIVE"
    }
  ]
}
```

`accounts` is an array of account summaries. Each summary contains only the account identifier and customer-visible fields. Account numbers are masked to show only their final four characters. A successful response for a customer with no accounts uses `"accounts": []`.

## Ownership and security rules

- Account Service owns account lookup and decides whether each returned account belongs to the resolved Party.
- Identity Service owns the authenticated principal and effective scoped grants; the browser is not an authorization authority.
- Do not query another service's tables directly or add cross-schema foreign keys.
- The browser calls the same-origin Next.js `GET /api/accounts` route. That route reads the authenticated access token from the server-side session and proxies the request to Account Service. Do not expose the token to browser JavaScript.
- The existing `GET /v1/accounts/{accountId}` contract remains unchanged.

## Request sequence

<!-- mermaid-checked: every participant uses `participant Id as "Label"`, no \n in aliases/messages/notes, every alt/opt/loop closed by end, no `:` inside any alias -->
```mermaid
sequenceDiagram
    participant Browser as "Customer Browser"
    participant Frontend as "Next.js Server"
    participant Account as "Account Service"
    participant Identity as "Identity Service"
    participant Store as "Account Store"
    Browser->>Frontend: Open account list
    Browser->>Frontend: GET /api/accounts with same-origin session cookie
    Frontend->>Account: GET /v1/accounts with server-held bearer token
    Account->>Identity: GET /v1/identity/me with bearer token
    alt Identity resolves active principal with account:read SELF grant
        Identity-->>Account: Principal with partyId and grants
        Account->>Store: Find accounts by resolved partyId
        Store-->>Account: Owned account summaries
        Account-->>Frontend: 200 AccountListResponse
        Frontend-->>Browser: 200 masked account list
        Browser-->>Browser: Render account list or empty state
    else Identity mapping or grant is not eligible
        Identity-->>Account: 403 or principal without required grant
        Account-->>Frontend: 403 Forbidden
        Frontend-->>Browser: 403 Forbidden
        Browser-->>Browser: Render access error
    else Identity Service unavailable
        Identity-->>Account: Connection or server failure
        Account-->>Frontend: Non-success dependency error
        Frontend-->>Browser: Non-success dependency error
        Browser-->>Browser: Render retryable error
    end
```

## Implementation notes for planning

- Extend the current account-read authorization boundary to authorize a Party-scoped list, without trusting a client-supplied Party ID.
- Add an account-owner lookup in the Account Service's own persistence boundary.
- Add a server-side frontend request and distinguish successful empty results from authorization and dependency errors.
- Preserve existing account-by-ID behavior and response shape.
