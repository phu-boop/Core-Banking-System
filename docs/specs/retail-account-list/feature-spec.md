# Feature Specification: Retail Customer Account List

**Feature Branch**: `retail-account-list`  
**Created**: 2026-12-10  
**Status**: Implemented
**Input**: User-approved next-feature proposal: allow a signed-in retail customer to view their own accounts.

## Scope Baseline

- **Discovery method**: Reviewed the accepted account-read authorization boundary in ADR-013, the current Identity and Account service scope, the frontend limitations, and the current-system guide.
- **Total items discovered**: 1 customer-facing capability.
- **Items in scope**: 1 — let an authenticated retail customer view a summary of accounts linked to their own Party.
- **Out of scope**: Account creation or state changes, balances, transactions, transfers, staff account search, and viewing another Party's accounts.

## User Scenarios & Testing

### User Story 1 — View my accounts (Priority: P1)

As an authenticated retail customer, I want to see the accounts linked to my own customer profile so I can identify which accounts I hold.

**Why this priority**: The current web application supports sign-in and Identity information, but does not yet expose the customer's account data. This is the smallest useful customer-facing banking view built on the existing self-account authorization capability.

**Independent Test**: Sign in as a customer with an active Identity mapping and one or more owned accounts; verify that the account list shows only those accounts and their summary details.

**Acceptance Scenarios**:

1. **Given** a signed-in customer with an active Identity mapping and accounts linked to that mapping's Party, **When** they open their account list, **Then** they see each owned account's masked account number, account type, currency, and current status.
2. **Given** a signed-in customer with no linked accounts, **When** they open their account list, **Then** they see a clear empty state and no unrelated account data.
3. **Given** a signed-in customer, **When** they attempt to request accounts for a different Party, **Then** the request cannot return that Party's accounts.

### User Story 2 — Understand access or service problems (Priority: P2)

As a customer, I want a clear message when my identity is not eligible or account information cannot be loaded, so I can distinguish an empty account list from a temporary problem.

**Why this priority**: Incorrectly showing an empty list for an authorization or service failure would mislead customers and could hide an operational problem.

**Independent Test**: Exercise an inactive/unmapped identity and an unavailable account-data service; verify access is denied or a recoverable error is shown, never a success-shaped empty result.

**Acceptance Scenarios**:

1. **Given** a signed-in user without an active Identity mapping to a Party, **When** they request their account list, **Then** access is denied and no account data is returned.
2. **Given** the account list cannot be loaded because a dependent service is unavailable, **When** the customer opens the page, **Then** they see an error state distinct from the no-accounts empty state and can retry.
3. **Given** a customer whose account is blocked or otherwise not active, **When** they view the list, **Then** the account remains visible with its actual status.

### Edge Cases

- The Identity mapping is active but has no Party ID: deny the account-list request; do not broaden the lookup.
- A caller supplies a Party ID that differs from the Party resolved from their authenticated identity: do not use the supplied value to select data.
- The customer has accounts in multiple states: include their owned accounts and display each account's actual state.
- The account service returns no accounts: show the empty state only when the lookup completed successfully.
- Identity or account data is unavailable: report a recoverable error without returning cached, fabricated, or cross-customer data.
- The customer signs out or their session expires while loading: require authentication again and do not display a prior customer's data.

## Requirements

### Functional Requirements

- **REQ-001**: An authenticated retail customer MUST be able to view a summary of every account linked to the Party resolved from their active Identity mapping.
- **REQ-002**: The account summary MUST show a masked account number, account type, currency, and current status. It MUST NOT reveal the full account number in this read-only list.
- **REQ-003**: The system MUST determine the Party from the authenticated Identity principal; a caller-supplied Party ID MUST NOT expand or change the data scope.
- **REQ-004**: The system MUST return no account data when the caller has no active Identity mapping with a Party ID or lacks the required self-account read permission.
- **REQ-005**: The account list MUST include the customer's accounts regardless of account status and MUST show each account's actual status.
- **REQ-006**: The customer interface MUST distinguish a successfully loaded empty account list from authorization failure and temporary service unavailability.
- **REQ-007**: When account information cannot be loaded, the interface MUST provide a retry action and MUST NOT present the failure as an empty successful result.
- **REQ-008**: This feature MUST remain read-only; it MUST NOT create, block, unblock, close, or transfer funds from an account.
- **REQ-009**: This feature MUST NOT expose balances, transaction history, or another customer's account data.

### Key Entities

- **Customer Identity**: The active internal identity associated with the authenticated customer and their Party.
- **Customer Account**: An account owned by a Party, with an account number, type, currency, and status.
- **Account List**: The view of all accounts the authenticated customer is authorized to see.

## Success Criteria

### Measurable Outcomes

- **SC-001**: In all authorization tests, a customer sees only accounts whose owner Party matches the Party resolved from that customer's active Identity mapping.
- **SC-002**: In all tests, an unmapped, inactive, or Party-less identity receives no account data.
- **SC-003**: Customers can distinguish an empty account list from an authorization or service error in every tested outcome.
- **SC-004**: Every account in the returned list displays its masked account number, type, currency, and actual status.
- **SC-005**: The feature performs no account mutation and returns no balance, transaction, or other-Party account information.

## Assumptions

- The user is a retail customer, not an operator, teller, or organization member.
- The existing Identity `account:read` self-scope is the authorization authority for this feature.
- Account numbers are masked by default, showing only the final four characters; no account data is cached across user sessions.
- All owned account statuses are included so customers can understand blocked or otherwise inactive accounts.
- No list-level account count limit or pagination behavior is specified in this business feature; it can be decided during API design if current domain limits require it.
- The project has no standalone constitution file. The approved boundaries in ADR-012 and ADR-013 apply: service owners enforce authorization, Identity is authoritative for the migrated self-read path, and cross-schema table access is not introduced.
