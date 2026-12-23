# Admin account resource scope

Admin account operations combine the verified Admin channel role with active Identity resource grants; a channel role alone must not expose account data.

## What Happened

For Core-Banking-System task `007-admin-branches-accounts`, branch catalog read was limited to `branch:read BRANCH` grants and staff account lookup/action used exact `ACCOUNT` scopes. The existing Admin channel role is `core-banking-admin:staff`; lookup uses `account:read`, changes use `account:manage`. The service resolves the active Identity principal and records its UUID as the actor. Staff lookup returns a masked summary rather than the customer detail shape. Project decisions do not define maker-checker for account block/unblock, so Corporate approval logic was not reused or inferred.

## Takeaway

Keep the Admin role and resource grant as separate checks; never let the channel role substitute for scope. Use exact account UUIDs, minimize lookup data, derive audit actor from Identity, and confirm an approved owner policy before adding dual control.

## History
- 2026-12-22 (Core-Banking-System/007-admin-branches-accounts): initial
