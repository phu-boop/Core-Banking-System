# t1 — Corporate Backend Slice

## Summary
Implemented the corporate organization, membership/mandate discovery, approval, transfer authorization, and audit backend slice for task `003-internet-banking-corporate`.

## Key Endpoints
- `GET /v1/organizations/current` and `/me` for active current-user organizations
- `GET /v1/organizations/{organizationId}/membership` and `/members/me`
- `GET /v1/organizations/{organizationId}/mandates` and `/members/me/mandates`
- `GET /v1/organizations/{organizationId}/approval-requests`
- Existing approval decision and history contracts remain protected by organization scope, maker-checker, active identity, and role/mandate eligibility
- Corporate `POST /v1/transfers` now requires an organization-scoped transfer or approval-submission grant

## Evidence
- Added active-user organization joins in `JdbcOrganizationRepository`
- Added current-user membership and mandate queries in `JdbcMembershipRepository`
- Added approval request listing and organization audit persistence in `JdbcApprovalRepository`
- Added organization-scoped corporate transfer submission authorization in `ChannelAuthorizationService`
- Existing approval idempotency, terminal status, history, and immutable audit behavior remains enforced

## Upstream Artifacts Consumed
- `.github/modernize/blocked-features-end-to-end/plan.md` — corporate workspace and authorization requirements
- `.github/modernize/blocked-features-end-to-end/.metadata/tasks.json` — task 003 acceptance scope
- `.github/modernize/rearchitecture/artifacts/project-profile.yaml` — project and baseline context

## Evidence Mapping
- plan.md#Corporate flows → current organization/membership/mandate discovery and approval-list contracts
- plan.md#Acceptance Tests#6 → approval-to-transfer authorization and organization isolation
- tasks.json#003-internet-banking-corporate → organization, mandate, approval, transfer, audit implementation
- project-profile.yaml#notes → 5deca74 baseline and unrelated edits preserved

## Test Results
- Command: `./mvnw -q -pl services/corporate-service -am test`
- Passed: 22
- Failed: 0
- Skipped: 0
- Command: `./mvnw -q -pl services/transfer-service -am test`
- Passed: 50
- Failed: 0
- Skipped: 0
