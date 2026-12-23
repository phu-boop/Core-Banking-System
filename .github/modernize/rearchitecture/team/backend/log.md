## [007-admin-branches-accounts] Admin branch and account access
- Codebase/domain discoveries: Admin channel role is `core-banking-admin:staff`; resource authorization still comes from active Identity grants. Branch catalog read is enumerated `branch:read BRANCH`; creation has a distinct `branch-service:branch-catalog-admin` role. Account block/unblock already persisted status history, but caller-supplied `X-Actor` was not authoritative.
- Wrong assumptions and corrections: Existing Account block/unblock endpoints did not yet require the Admin channel role, and the staff lookup contract was not present. Account `account:read ACCOUNT` is active and supports exact-resource lookup without reusing customer `SELF`.
- Debugging dead-ends and what worked: A test correlation header set before account creation changed the Party reference mock key and caused an unrelated 422; setting it only for the status mutation restored the intended setup.
- Techniques/patterns worth reusing: Resolve active Identity principal for Admin operations, gate the Admin client role directly from verified JWT resource access, compare canonical UUID scope tuples, and audit with Identity `userId`. Return a masked/minimized account DTO for the exact staff lookup.
- Learnings consumed: [(none)]

## [t1/003-internet-banking-corporate] Corporate backend workspace slice
- Codebase/domain discoveries: Corporate authorization is enforced across JWT organization grants, active Identity membership, role/mandate eligibility, approval state, and immutable audit. Approval decisions are authority-bound by the current approval step and active membership/mandate.
- Wrong assumptions and corrections: A JWT corporate grant precheck on approval decisions was too narrow; the existing contract authorizes eligible active members with matching role and mandate and separately enforces maker-checker.
- Debugging dead-ends and what worked: The corporate integration suite passed after removing the extra decision grant gate; membership/mandate eligibility, organization isolation, idempotency, and terminal status remained authoritative in the repository.
- Learnings consumed: [backend/admin-account-resource-scope]
