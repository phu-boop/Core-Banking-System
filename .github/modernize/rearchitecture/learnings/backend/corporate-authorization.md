# Corporate authorization

Corporate authorization combines organization-scoped JWT grants with active membership and mandate eligibility; approval decisions must also enforce the approval step and maker-checker.

## What Happened

For Core-Banking-System task `003-internet-banking-corporate`, the backend gained current-user organization discovery and current membership/mandate visibility. Approval decisions were not gated only by a JWT permission because the existing contract uses active membership role and mandate eligibility. Transfer submission was gated by organization-scoped transfer submission or approval submission grants.

## Takeaway

Keep organization scope in the transfer and organization services. Use Identity resolution for the canonical actor, repository membership/mandate checks for approver eligibility, maker-checker for separation of duties, and append-only audit/decision history for evidence.

## History
- 2026-12-22 (Core-Banking-System/t1): initial
