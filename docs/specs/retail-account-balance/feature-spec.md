# Feature Specification: Retail Customer Posted Account Balance

**Feature Branch**: `retail-account-balance`  
**Created**: 2026-12-21  
**Status**: Approved scope; implementation in progress  
**Input**: Show the authenticated retail customer the Ledger-posted balance of their own accounts.

## Scope Baseline

- **Discovery method**: Reviewed the implemented retail account-list contract, the account and Ledger service boundaries, the internal Ledger balance response, and the Core Banking customer UI guidance.
- **Items in scope**: Show the posted Ledger balance for each account returned in the authenticated customer's account list, with currency and `asOf` time.
- **Items out of scope**: Available balance, holds, pending or unresolved transfer adjustments, transaction history, statements, account mutations, and balances for another Party.
- **User decision**: MVP shows posted Ledger balance only. It must not be labelled as available balance.

## User Scenarios & Testing

### User Story 1 - View my posted account balances (Priority: P1)

As an authenticated retail customer, I want to see the posted balance beside each of my accounts so I can understand the amount currently recorded by the Ledger.

**Why this priority**: Customers need an authoritative balance before deciding whether to initiate an internal transfer. The balance must remain Ledger-owned and must not imply that pending or unresolved activity is available to spend.

**Independent Test**: Sign in as a customer with two owned accounts and posted Ledger entries. Verify both balances, currency, and `asOf` values; then verify a valid zero balance is shown as zero.

**Acceptance Scenarios**:

1. **Given** a signed-in customer with an active Identity mapping and owned accounts, **When** they open their account list, **Then** each account displays its Ledger-posted balance and currency.
2. **Given** a customer's account has no posted entries, **When** its balance is loaded, **Then** the UI displays a valid zero balance rather than an error or blank value.
3. **Given** an account belongs to another Party, **When** its balance is requested, **Then** no balance is returned.
4. **Given** the Ledger is unavailable or returns an invalid response, **When** the customer opens the account list, **Then** the balance is shown as unavailable with a retry action, never as zero.
5. **Given** a transfer is `PROCESSING` or otherwise unresolved, **When** the customer views the balance, **Then** that unresolved amount is not described as an available-balance adjustment.

### Edge Cases

- A customer has no accounts: preserve the existing successful empty-account state and make no balance requests.
- The customer has an account but its balance service call fails: keep the account visible and show a balance-specific retryable error.
- The account is blocked or closed: retain the account and show the Ledger balance without suggesting it can be used for a transfer.
- The Ledger response has a different account ID, unsupported currency, malformed amount, or invalid timestamp: reject the response and show an unavailable state.
- The Ledger returns a zero balance: show zero; do not treat it as a missing response.
- The account list belongs to a previous session after sign-out or identity change: do not retain its balance in the new session.

## Requirements

### Functional Requirements

- **REQ-001**: An authenticated retail customer MUST be able to view the Ledger-posted balance for each account in their own account list.
- **REQ-002**: The system MUST derive the authorized Party from the active Identity principal and MUST NOT accept a caller-supplied Party ID or account owner scope.
- **REQ-003**: The Account Service MUST verify that the requested account belongs to the caller's authorized Party before requesting or returning its Ledger balance.
- **REQ-004**: A displayed balance MUST represent posted Ledger entries only, include its currency and `asOf` timestamp, and MUST NOT be labelled as available balance.
- **REQ-005**: A valid zero balance MUST be displayed as zero. Authorization, configuration, invalid-response, and service failures MUST remain distinct and MUST NOT be represented as zero.
- **REQ-006**: The browser MUST access the balance through the same-origin frontend proxy; bearer tokens and service credentials MUST remain server-side.
- **REQ-007**: Failure to retrieve a balance MUST NOT hide the account or prevent the customer from retrying that balance.
- **REQ-008**: The feature MUST be read-only and MUST NOT alter Account, Transfer, or Ledger state.
- **REQ-009**: Pending or unresolved transfers, holds, transaction history, fees, and other adjustments MUST NOT be inferred or included in the posted balance.

### Key Entities

- **Customer Account**: An account visible to the authenticated customer through the Account Service's Party-scoped authorization.
- **Ledger Balance**: The exact signed total of posted Ledger entries for one account, with currency and query timestamp.

## Success Criteria

### Measurable Outcomes

- **SC-001**: 100% of tested balance reads return only an account owned by the caller's Identity-resolved Party.
- **SC-002**: 100% of tested Ledger failures and malformed responses display an unavailable/error state, never a zero balance.
- **SC-003**: 100% of tested zero balances display as zero, while non-zero balances preserve their exact decimal value.
- **SC-004**: Every rendered balance includes its currency and Ledger response timestamp.
- **SC-005**: No balance read changes account, transfer, journal, or notification data.

## Assumptions

- Ledger remains the sole authority for posted balances; Account Service only authorizes the account and composes the response.
- The existing internal Ledger balance endpoint calculates the sum of posted journal entries and returns `currency` and `asOf`.
- The existing `account:read` `SELF` grant remains the authorization for customer balance reads.
- The current customer account list is not paginated; the UI loads a balance independently for each returned account so one unavailable balance does not turn the entire account list into an error.
- The local/dev Ledger endpoint is used only through server-to-server traffic. Production exposure and service-to-service authentication remain governed by the Phase 8 security/release gate.
