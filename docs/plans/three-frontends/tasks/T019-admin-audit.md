# T019 — Admin audit search

**Plan item:** 3.7 · **Requirements:** REQ-019 · **Priority:** P2 · **Route:** `/audit`

## Objective
Verify the audit API authorization and data handling before connecting an Admin-specific search interface.

## T001 source-verified baseline
`GET /v1/audit/records` exists with actor/resource/organization/branch filters and a limit, and requires `audit:read` via audit-specific claims. It has no page/offset parameter; Admin role mapping, redaction, retention, and audit-of-audit were not verified. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Sequence
1. Trace audit controller, current `audit_permissions`/`audit_grants`, client role/audience, filters, and response fields.
2. Confirm Admin scope, allowed search criteria, pagination, retention, redaction, and audit-of-audit policy.
3. Keep search blocked until the Admin policy is verified; never query audit storage directly.
4. When verified, implement read-only search/detail with immutable records and no sensitive field overexposure.
5. Test permission denial, redaction, pagination, and audit-of-audit behavior.

## Acceptance
- Only authorized, redacted audit events are visible.
- No edit/delete controls exist.
- Legacy permissions are not assumed to be Admin authorization.
