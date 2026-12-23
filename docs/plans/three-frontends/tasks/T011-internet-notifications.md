# T011 — Internet Banking notifications

**Plan item:** 2.5 · **Requirements:** REQ-011 · **Priority:** P2 · **Route:** `/notifications`

## Objective
Provide an authorized customer notification inbox, unread summary, item detail, and mark-as-read behavior.

## T001 source-verified baseline
The public API has a user-scoped `GET /v1/notifications` (default limit 50) and `POST /v1/notifications/{notificationId}/read`. No customer-facing GET-by-ID route was found; detail currently depends on an inbox-returned item. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Sequence
1. Verify Notification API list/detail/read contracts, ownership, pagination, unread semantics, and error behavior.
2. Integrate through the existing server-side BFF and validate full response shapes.
3. Implement list, empty/loading/error, unread badge, detail, and mark-read with backend-confirmed state.
4. Verify stale response/race behavior and idempotent read updates.
5. Test cross-customer denial, pagination, unread count semantics, and responsive screen-reader states.

## Acceptance
- Unread count matches the backend-defined scope, not an invented total.
- Mark-read state is shown only after a confirmed backend result.
- No notification content is fabricated or exposed across users.
