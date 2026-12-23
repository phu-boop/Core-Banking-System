# T010 — Internet Banking Corporate

**Plan item:** 2.4 · **Requirements:** REQ-010 · **Priority:** P3 · **Route:** `/corporate`

## Objective
Keep Corporate capabilities safely blocked until organization membership, mandate, approval, and execution are verified end-to-end.

## T001 source-verified baseline
Organization create and exact-ID read, organization-scoped membership/mandate, approval request/decision/history, and transfer execution building blocks exist. There is no current-user organization discovery endpoint; listing members requires membership-management permission, so it is not a self-service membership list. Keep the route blocked pending discovery and end-to-end policy verification. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Gate and sequence
1. Verify organization discovery and membership APIs, caller identity, scopes, account ownership, and response contracts.
2. Verify mandate rules and approval/maker-checker workflow against transfer execution and audit.
3. Define organization switching and revoked-membership behavior from backend authority.
4. If any capability is missing, keep the page `BLOCKED` with the missing backend work and no forms/actions.
5. Only after all gates pass, create a separate implementation design and tests for each approved Corporate workflow.

## Acceptance
- No organization is inferred from customer profile data.
- No approval workflow or transfer action is fabricated.
- Every enabled operation is authorized and scoped by backend services and auditable.
