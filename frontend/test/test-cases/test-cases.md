# Frozen Baseline Behavior Specification

Source snapshot: `/tmp/core-banking-baseline-001` (`frontend/` and `services/`).
Scope: blocked legacy, Internet Banking, Admin, and Teller features plus existing working account, transfer, notification, identity, and directory behavior.
External dependencies: mock mode. Keycloak/auth issuer may be a non-routable local loopback URL. No live Azure or deployed API credentials are used.

## Route and capability contract

1. Legacy `/admin/users` remains routed and exposes the existing directory capability.
2. Legacy customers, approvals, and reports/audit navigation entries remain unavailable and must not become clickable routes.
3. Legacy dashboard may display placeholder summaries, but must not present unimplemented finance actions as completed.
4. Internet Banking `/corporate` remains a secure blocked placeholder until organization discovery and the approved transfer journey exist.
5. Internet Banking `/transactions` remains a secure blocked placeholder until a customer-authorized transaction-history contract exists.
6. Admin `/users` exposes only documented directory capabilities backed by scoped authorization.
7. Admin provisioning and account mutations remain blocked until private/operator policy is implemented.
8. Teller customer, account, deposit, withdrawal, receipt, and history workflows remain explicit prerequisites and must not call invented APIs.
9. Only implemented application sections have routes.
10. A protected route redirects unauthenticated sessions to login.

## Identity and authorization contract

11. Keycloak web clients use authorization code + PKCE with exact callback URLs.
12. Browser code never receives or forwards access tokens to its own mutation requests.
13. Server-to-server calls use configured bearer authentication.
14. Identity responses require an active principal and explicit Party/grants when access is complete.
15. A principal authenticated by Identity but lacking Party/grants is reported as incomplete access setup.
16. Directory reads preserve explicit permission scope and deny cross-party reads.
17. Admin and Teller channel roles/audiences remain separate from the retail web channel.
18. Private provisioning endpoints must not be exposed in browser-facing routes.
19. Protected mutations require same-origin requests.
20. Cross-account, cross-party, cross-branch, and cross-organization access is denied server-side.

## Account and transfer contract

21. Account list responses are strict allowlisted summaries; malformed or unmasked entries are rejected.
22. Balance responses bind account ID, currency, amount precision, and timestamp exactly.
23. Internal transfer commands require a configured branch and server-owned scope.
24. Transfer requests reject malformed UUIDs, zero/over-scale/same-account amounts, and browser-supplied scope.
25. Transfer retry replay uses the same idempotency key only for the identical payload.
26. Timeout, unavailable submit, or unparseable success is never presented as a completed or failed transfer.
27. Ambiguous backend outcomes remain `PROCESSING`.
28. Corporate approval and transfer execution must form one organization-, membership-, mandate-, account-, and approval-authorized flow.
29. Direct Ledger calls for Teller cash operations are prohibited.
30. Teller deposits and withdrawals require drawer, branch, available-funds, limits, idempotency, posting, and audit contracts.

## Notification, reporting, audit, and history contract

31. Notification counts include only unread valid inbox entries.
32. Notification API responses are allowlisted and malformed payload fields are stripped or rejected according to contract.
33. Notification read mutations use same-origin proxy paths and map authorization/service status distinctly.
34. Audit search, when enabled, requires channel scope, redaction, retention, audit-of-audit, and stable pagination.
35. Customer, Teller, and receipt history use authoritative paged APIs and mask PII; Ledger is never used as a browser-facing history source.

