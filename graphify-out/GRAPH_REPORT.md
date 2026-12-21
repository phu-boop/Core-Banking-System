# Graph Report - Core-Banking-System  (2026-12-21)

## Corpus Check
- 705 files · ~202,409 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 39 file(s) not represented in the graph (top: .example 17, (none) 16, .css 2)

## Summary
- 7081 nodes · 13821 edges · 496 communities (382 shown, 114 thin omitted)
- Extraction: 95% EXTRACTED · 5% INFERRED · 0% AMBIGUOUS · INFERRED: 752 edges (avg confidence: 0.85)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `e41c7404`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- 01 — Identity and Account Seeding Roadmap
- path
- IdentityMappingRepository
- retail-transfer-authorization/checkpoints/tasks-to-impl.yaml
- containers
- containers
- traceability_chain
- service-template/src/main/resources/application.yml
- upstream_artifacts_consumed
- identity-service/src/main/resources/application.yml
- party-service/src/main/resources/application.yml
- app/page.tsx
- OrganizationEndpointIntegrationTests
- traceability_chain
- plan-to-tasks.yaml
- branch-service/src/main/resources/application.yml
- files_changed
- transfer-form-client.tsx
- retail-account-list/batch-report.yaml
- spec-to-plan.yaml
- tasks-to-impl.yaml
- steps
- notification-api-core.mjs
- uuid
- Phase 1 — Technical Foundation
- org.springframework.web.bind.annotation.PostMapping
- Feature Specification: Channels, Audit, Notification and Reporting
- architecture/BANKING_ARCHITECTURE.md
- Chi tiết từng phase
- evidence_mapping
- com.banking.platform.audit.domain.AuditRecord
- DatabaseConfigurationTests.java
- spring
- Chi tiết quyết định
- Implementation Plan: Provider-Neutral Interbank Transfer
- Decisions
- API Contracts
- compilerOptions
- Feature Specification: Corporate Approval Core
- Banking Clone — Kiến trúc hệ thống
- Phase 2 — Identity, Party, Corporate and Branch
- 02 — Codebase Clean-Layer Architecture Roadmap
- Business Rules
- Feature Specification: Provider-Neutral Interbank Transfer
- PROJECT_ROADMAP.md
- containers
- batch-report.yaml
- files_changed
- Implementation Plan: Corporate Approval Core
- org.springframework.boot.autoconfigure.SpringBootApplication
- corporate-service/src/main/resources/application.yml
- spring
- Service Template
- BranchStatus
- AccountEndpointIntegrationTests
- Phase 2 — Decision Gate
- payment-service/src/main/resources/application.yml
- audit-service/src/main/resources/application.yml
- security
- ADR-001: Microservices Architecture
- ADR-005: VND Only
- ADR-006: Internal + Interbank Transfer
- ADR-008: Loan Excluded from MVP
- interbank-transfer/checkpoints/tasks-to-impl.yaml
- files_changed
- client
- health
- Identity Provisioner PostgreSQL Role Audit
- package.json
- spring
- IdentitySecurityConfiguration
- ADR-003: Multi-channel Banking
- ADR-004: Shared PostgreSQL, Schema-per-service
- notification-unread-badge/checkpoints/plan-to-tasks.yaml
- ADR-009: Multi-branch Banking
- ADR-011: Phase-based Configuration and Secret Management
- T012
- Logical ERD — Banking Clone
- T013
- transfer-api.ts
- management
- files_changed
- JdbcMembershipRepository.java
- Event Contracts
- traceability
- GEMINI.md
- 00-validate-local-credentials.sh
- com.banking.platform:branch-service
- com.banking.platform:corporate-service
- com.banking.platform:identity-service
- com.banking.platform:party-service
- com.banking.platform:service-template
- T012
- T003
- T004
- containers
- T006
- T007
- T008
- T012
- T014
- org.springframework.transaction.annotation.Transactional
- Implementation Plan: Retail Customer Account List
- com.banking.platform:transfer-service
- validation
- metadata
- containers
- IdentityProvisionerCli
- api-documentation/checkpoints/batch-report.yaml
- Centralized API Documentation Repository Audit
- OidcKeycloakAdminClient
- Migration Summary Report
- retail-account-list/checkpoints/plan-to-tasks.yaml
- traceability
- Smoke Test Verdict
- summary
- Decisions
- Centralized API Documentation Implementation Plan
- Requirements Quality Checklist
- .createValidated
- com.banking.platform:core-banking-system
- channels-operations/checkpoints/tasks-to-impl.yaml
- notification-service/src/main/resources/application.yml
- ReportingAuthorizationService
- notification-unread-badge/checkpoints/spec-to-plan.yaml
- 6. Implementation tasks
- spring
- ref_node_assert
- spring
- retail-account-list/checkpoints/spec-to-plan.yaml
- 3. Existing endpoint inventory
- User Access and Administration UI Plan
- ProvisioningService.java
- com.banking.platform:payment-service
- reporting-service/src/main/resources/application.yml
- channels-operations/checkpoints/spec-to-plan.yaml
- Phase 4 - Retail Internal Transfer va Teller
- postgres
- org.springframework.boot.context.properties.ConfigurationProperties
- Implementation Plan: Channels, Audit, Notification and Reporting
- services
- summary
- org.junit.jupiter.api.BeforeEach
- environment
- identity/web/CorrelationIdFilterTests.java
- Phase 6 - Provider-Neutral Interbank Transfer
- JdbcPaymentRepository
- Banking Clone — Architecture Document
- Phase 7 Spec-Level Research
- ADR-007: Configurable Corporate Approval
- Phase 3 - Account va Ledger
- Requirements Quality Checklist
- 8. Testing strategy
- com.banking.platform:account-service
- com.banking.platform:ledger-service
- com.banking.platform:audit-service
- NotificationStatus
- containers
- 12. Recommended Phase 2 decision options
- 4. Required configuration
- files_changed
- RetailTransferService.java
- ReportingRepository
- T001
- summary
- JdbcProvisioningRepository
- ApprovalPolicyService
- validation
- Centralized API Documentation Implementation Report
- Implementation Plan: Production Readiness
- DeviceAuthorizationClient
- Phase 7 - Channels, Audit, Notification and Reporting
- channels-operations/checkpoints/batch-report.yaml
- production-readiness/checkpoints/spec-to-plan.yaml
- com.banking.platform:api-docs-service
- .requireRetailSubmit
- retail-transfer-authorization/checkpoints/plan-to-tasks.yaml
- RetailTransferRecord
- org.springframework.security.oauth2.jwt.Jwt
- Service postgres
- ChannelContext
- ProvisioningApiClient
- com.banking.platform:notification-service
- Phase 7 Smoke Test Verdict
- test_results
- containers
- containers
- validation
- containers
- Bounded Contexts
- account_service
- notification_service
- containers
- org.slf4j.Logger
- IdentityPrincipalEndpointIntegrationTests
- containers
- OidcIdentityPrincipalClient
- containers
- reporting_service
- com.banking.platform:reporting-service
- transfer_service
- workspace
- Kubernetes Deployment Catalog
- containers
- containers
- containers
- CorporateExceptionHandler.java
- BranchEndpointIntegrationTests
- data
- ProvisioningRepository
- environment
- keycloak
- retail-transfer-authorization/checkpoints/spec-to-plan.yaml
- RetailSeedService
- healthcheck
- CORPORATE-CANONICAL-IDENTITY
- identity-response.mjs
- ProvisioningService
- account
- kustomization.yaml
- production-readiness/checkpoints/batch-report.yaml
- account
- audit
- api_docs_module
- docker_images
- focused_log_redaction
- CURRENT_STATUS.md
- test_results
- workspace
- audit
- workspace-smoke.sh
- module_counts
- production-readiness/checkpoints/tasks-to-impl.yaml
- module_counts
- Identity Provisioner PostgreSQL Role Remediation Plan
- DR_DEPENDENCY_SMOKE_TEST_PLAN.md
- branch
- ledger_service
- JournalRequest
- workspace_smoke
- branch
- corporate
- org.springframework.http.ResponseEntity
- corporate
- setup-minikube-local.sh
- identity
- identity
- Hướng dẫn hệ thống hiện tại
- org.springframework.stereotype.Service
- party
- Implementation Plan: Notification Unread Badge
- party
- payment
- payment
- reporting
- JdbcApprovalPolicyRepository
- reporting
- transfer
- transfer
- com.banking.platform.notification.domain.NotificationRecord
- NotificationRepository
- BranchService.java
- HttpLedgerExecutionClient
- AGENTS.md
- ProvisioningEndpointIntegrationTests
- Core Banking design system
- ref_node_assert
- DeviceAuthorizationClientTests.java
- org.springframework.web.client.RestTemplate
- navigation
- com.banking.platform.transfer.domain.RetailTransferRecord
- ProvisionerRetailSeedProperties
- PRIVATE-IDENTITY-CONTRACT
- identity-response.d.mts
- { GET, POST }
- PRIVATE-IDENTITY-CONTRACT
- JdbcLedgerRepository
- Corporate Service
- Phase 8 Release Checklist
- plan/checkpoints/batch-report.yaml
- upstream_artifacts_consumed
- PRIVATE-IDENTITY-CONTRACT
- com.banking.platform:identity-provisioner
- Phase 8 - Production Readiness
- CURRENT_SYSTEM_GUIDE.vi.md
- PRIVATE-PARTY-CONTRACT
- traceability
- identity-service
- LedgerService
- DatabaseOwnershipIntegrationTests
- environment
- T007
- frontend-retail-transfer-ui/batch-report.yaml
- ScopeType
- PartyType
- ApprovalWorkflowService.java
- org.springframework.context.annotation.Bean
- identity-directory-response.d.mts
- com.banking.platform:identity-provisioner-cli
- TransferStatus
- NotificationSecurityConfiguration
- logging
- evidence_mapping
- verify-device-grant.sh
- com.banking.platform.ledger.domain.JournalResponse
- Page patterns
- consumer
- ProvisionerSecurityConfiguration
- com.banking.platform.transfer.domain.TransferRecord
- retail-seed
- JdbcRetailSeedStore
- icon.tsx
- kafka-ui
- Core Banking product flows
- MembershipController
- account-api.test.mjs
- Branch Service
- T001
- CorporateSecurityProperties
- T002
- .create
- T005
- account
- ProvisioningApiClientTests
- Requirements Quality Checklist
- T006
- org.springframework.web.client.RestClient
- PartyEndpointIntegrationTests
- Implementation Plan: Retail Transfer User Interface
- T001
- retail-transfer-authorization/batch-report.yaml
- account-service/src/main/resources/application.yml
- ADR-013: Identity-Authoritative User Authorization
- T002
- identity-provisioner/src/main/resources/application.yml
- layout.tsx
- org.springframework.security.access.prepost.PreAuthorize
- T006
- client
- health
- health
- java.net.URI
- T009
- management
- security
- party-service
- T010
- ADR-014: Role, Permission and Identity Grant Framework
- .listForParty
- ledger_replay
- Core Business Workflows
- account-service
- Main
- OidcPartySeedClient
- spring
- summary
- Implementation Plan: Retail Internal Transfer Authorization and Eligibility
- OrganizationStatus
- files_changed
- transfer
- IdentityProvisionerCli.java
- account-service
- T010
- T019
- evidence_mapping
- com.banking:banking
- Core Banking frontend implementation standards
- account-api-core.d.mts
- files_changed
- Identity Provisioner
- TransferExceptions
- transfer-service/src/main/resources/application.yml
- health
- ADR-002: Retail + Corporate Banking
- ADR-010: Phase 1 Technical Baseline
- summary
- Core Banking frontend
- ApprovalPolicyStatus
- JdbcApprovalRepository
- producer
- transfer-api-core.d.mts
- .createRetailSeed
- Authorization Data Dictionary
- org.springframework.web.client.RestClient
- upstream_artifacts_consumed
- AccountServiceTests
- OidcKeycloakAdminClientTests.java
- Outbox Backlog, Retry, and Replay Runbook
- JdbcPartyIdempotencyStore
- traceability
- health
- notification
- kafka
- AccountSeedResult
- T011
- T015
- T016
- T018
- T022
- T025
- notification-service/src/main/resources/application-local.yml
- ApprovalDecision
- Research — Retail Internal Transfer Authorization
- JdbcApproverEligibilityClient
- traceability
- PaymentRepository
- frontend_step_7
- IdentityServiceUnavailableException.java
- Alert Response Runbook
- Service Recovery Runbook
- notification_service_step_7
- T003
- T004
- T005
- T006
- T007
- T008
- T009
- T010
- T011
- T012
- T013
- T014
- T015
- T016
- T018
- T019
- T021
- transfer_service_step_7
- flyway
- outbox
- flyway
- Local Retail seed
- SeedIntegrationException
- Backup and Restore Rehearsal
- notification-api-core.d.mts
- Phase 7
- CreateApprovalPolicyRequest
- seed-retail-transfer-test.sh
- RetailSeedPrepareRequest.java
- security
- corporate
- RetailTransferServiceTests
- Disaster Recovery and Dependency-Failure Smoke Test Plan
- Independent Service Rollback Rehearsal
- Phase 8 Security, Recovery, and Rollback Evidence
- Party Service
- Phases 3-6
- AccountNotFoundException
- NOTIFICATION_INBOX_UPDATED_EVENT
- NotificationService
- AccountService
- JdbcAccountRepository
- NotificationKafkaConfiguration.java
- JdbcMembershipRepository
- org.junit.jupiter.api.Test
- JdbcAccountIdempotencyStore

## God Nodes (most connected - your core abstractions)
1. `OrganizationEndpointIntegrationTests` - 47 edges
2. `IdentityPrincipalEndpointIntegrationTests` - 40 edges
3. `ProvisioningEndpointIntegrationTests` - 39 edges
4. `AccountService` - 36 edges
5. `RetailSeedService` - 32 edges
6. `RetailTransferRecord` - 31 edges
7. `PaymentRepository` - 30 edges
8. `NotificationRepository` - 29 edges
9. `ProvisioningService` - 28 edges
10. `environment` - 28 edges

## Surprising Connections (you probably didn't know these)
- `Step 1.2: Create the client-side badge` --references--> `requestNotificationProxy()`  [INFERRED]
  docs/plan/notification-unread-badge/plan.md → frontend/src/lib/notification-api-core.mjs
- `Step 6: Expose approval APIs and enforce command safety` --references--> `CorporateExceptionHandler`  [INFERRED]
  docs/plan/phase/corporate-approval/plan.md → services/corporate-service/src/main/java/com/banking/platform/corporate/web/CorporateExceptionHandler.java
- `Phase 2 — Apply the proven boundary to service-owned adapters` --references--> `ProvisioningRepository`  [INFERRED]
  docs/plans/02-CODEBASE-CLEAN-ARCHITECTURE.md → services/identity-provisioner/src/main/java/com/banking/platform/identityprovisioner/application/port/out/ProvisioningRepository.java
- `11. Audit` --references--> `AuditRecord`  [INFERRED]
  docs/domain/BOUNDED_CONTEXTS.md → services/audit-service/src/main/java/com/banking/platform/audit/domain/AuditRecord.java
- `Phase 2 — User Story 1: View my accounts` --references--> `validateSecureUrl()`  [INFERRED]
  docs/plan/retail-account-list/plan.md → frontend/src/lib/secure-url.mjs

## Import Cycles
- None detected.

## Communities (496 total, 114 thin omitted)

### Community 0 - "01 — Identity and Account Seeding Roadmap"
Cohesion: 0.10
Nodes (21): 01 — Identity and Account Seeding Roadmap, 1.1 Identity, roles, and provisioning, 1.2 Current role and permission status, 1.3 Keycloak and existing seed material, 1.4 Owner-service and authorization gaps that block safe demo seeding, 1.5 Existing verification baseline, 1. Audit findings, 2. Approval gates before implementation (+13 more)

### Community 1 - "path"
Cohesion: 0.05
Nodes (18): AccountArchitectureTests, AuditArchitectureTests, CorrelationIdFilter, BranchArchitectureTests, CorrelationIdFilter, CorporateArchitectureTests, ProvisionerArchitectureTests, CorrelationIdFilter (+10 more)

### Community 2 - "IdentityMappingRepository"
Cohesion: 0.07
Nodes (13): IdentityPrincipalService, IdentityUserDirectoryService, IdentityMappingRepository, IdentityUserDirectoryRepository, IdentityMapping, IdentityRoleAssignmentSummary, IdentityStatus, ACTIVE (+5 more)

### Community 3 - "retail-transfer-authorization/checkpoints/tasks-to-impl.yaml"
Cohesion: 0.07
Nodes (27): metadata, generated, last_updated, source_tasks, pending_tasks, summary, completed_tasks, completion_percentage (+19 more)

### Community 4 - "containers"
Cohesion: 0.04
Nodes (48): env, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe, securityContext (+40 more)

### Community 5 - "containers"
Cohesion: 0.05
Nodes (48): env, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe, startupProbe (+40 more)

### Community 6 - "traceability_chain"
Cohesion: 0.04
Nodes (46): changes, file, files_changed, metadata, generated, last_updated, source_tasks, pending_tasks (+38 more)

### Community 7 - "service-template/src/main/resources/application.yml"
Cohesion: 0.05
Nodes (42): name, import, password, url, username, password, url, username (+34 more)

### Community 8 - "upstream_artifacts_consumed"
Cohesion: 0.06
Nodes (31): artifact, used_for, artifact, used_for, artifact, used_for, artifact, used_for (+23 more)

### Community 9 - "identity-service/src/main/resources/application.yml"
Cohesion: 0.05
Nodes (40): name, import, password, url, username, password, url, username (+32 more)

### Community 10 - "party-service/src/main/resources/application.yml"
Cohesion: 0.05
Nodes (40): name, import, password, url, username, password, url, username (+32 more)

### Community 11 - "app/page.tsx"
Cohesion: 0.08
Nodes (42): nextConfig, next-auth@^5.0.0-beta.32, AccountListClient(), AccountListClientProps, AccountListResult, accountMessage(), statusLabel(), AccountsPage() (+34 more)

### Community 12 - "OrganizationEndpointIntegrationTests"
Cohesion: 0.17
Nodes (3): PartyReferenceResponse, PartyReferenceClient, OrganizationEndpointIntegrationTests

### Community 13 - "traceability_chain"
Cohesion: 0.04
Nodes (45): change_type, changes, description, file, files_changed, metadata, generated, last_updated (+37 more)

### Community 14 - "plan-to-tasks.yaml"
Cohesion: 0.06
Nodes (35): description, item_id, notes, tasks, metadata, generated, source_plan, target_tasks (+27 more)

### Community 15 - "branch-service/src/main/resources/application.yml"
Cohesion: 0.05
Nodes (36): name, branch, security, import, password, url, username, health (+28 more)

### Community 16 - "files_changed"
Cohesion: 0.10
Nodes (20): files_changed, T001, T002, T003, T007, T008, T014, T015 (+12 more)

### Community 17 - "transfer-form-client.tsx"
Cohesion: 0.09
Nodes (27): accountErrorMessage(), accountLabel(), AccountLookup, AccountSummary, errorState(), RetailTransferForm(), reconcileTransfer(), submitTransfer() (+19 more)

### Community 18 - "retail-account-list/batch-report.yaml"
Cohesion: 0.09
Nodes (22): batch_id, blocked_tasks, reason, required_task_ids, task_id, completed_tasks, endpoint_probes, method (+14 more)

### Community 19 - "spec-to-plan.yaml"
Cohesion: 0.09
Nodes (22): metadata, generated, source_spec, target_plan, missing_requirements, orphan_plan_items, items, phase (+14 more)

### Community 20 - "tasks-to-impl.yaml"
Cohesion: 0.07
Nodes (26): metadata, generated, last_updated, source_tasks, pending_tasks, summary, completed_tasks, completion_percentage (+18 more)

### Community 21 - "steps"
Cohesion: 0.06
Nodes (60): runs-on, steps, runs-on, steps, runs-on, steps, runs-on, steps (+52 more)

### Community 22 - "notification-api-core.mjs"
Cohesion: 0.15
Nodes (24): errorMessage(), formattedDate(), InboxState, NotificationInbox(), loadNotifications(), markRead(), NotificationUnreadBadge(), handleVisibilityChange() (+16 more)

### Community 23 - "uuid"
Cohesion: 0.04
Nodes (9): CreateMembershipRequest, CreateOrganizationRequest, RetailSeedResponse, PrivateIdentityPrincipalResponse, BalanceResponse, CreatePartyCommand, PartyIdempotencyRecord, IndividualProfileResponse (+1 more)

### Community 24 - "Phase 1 — Technical Foundation"
Cohesion: 0.10
Nodes (20): 1.1 — Chốt technical baseline, 1.2 — Tạo service template tối thiểu, 1.3 — Thiết lập database ownership, 1.4 — Cấu hình, secrets và security boundary, 1.5 — Reliability foundations, 1.6 — Logging và observability, 1.7 — CI và kiểm thử nền tảng, Bao gồm (+12 more)

### Community 25 - "org.springframework.web.bind.annotation.PostMapping"
Cohesion: 0.12
Nodes (9): AccountController, AccountEligibilityController, RetailSeedAccountController, StateChangeRequest, NotificationAttempt, NotificationRecord, NotificationRequest, NotificationController (+1 more)

### Community 26 - "Feature Specification: Channels, Audit, Notification and Reporting"
Cohesion: 0.10
Nodes (20): Assumptions, Edge Cases, Feature Specification: Channels, Audit, Notification and Reporting, Functional Requirements, Key Entities, Measurable Outcomes, NEEDS CLARIFICATION, Requirements (+12 more)

### Community 28 - "Chi tiết từng phase"
Cohesion: 0.12
Nodes (17): Banking Clone — Lộ trình triển khai đề xuất, Chi tiết từng phase, Later — Loan, Ngoài phạm vi MVP, Nguyên tắc chia giai đoạn, Phase 0 — Hoàn tất thiết kế và quyết định MVP, Phase 1 — Nền tảng kỹ thuật, Phase 2 — Identity, Party, Corporate cơ bản và Branch (+9 more)

### Community 29 - "evidence_mapping"
Cohesion: 0.10
Nodes (21): evidence_mapping, T003, T004, T007, T008, T009, evidence, output (+13 more)

### Community 30 - "com.banking.platform.audit.domain.AuditRecord"
Cohesion: 0.19
Nodes (4): AuditService, AuditRepository, JdbcAuditRepository, AuditServiceTests

### Community 31 - "DatabaseConfigurationTests.java"
Cohesion: 0.16
Nodes (3): DatabaseConnectionProperties, ServiceTemplateApplication, DatabaseConfigurationTests

### Community 32 - "spring"
Cohesion: 0.22
Nodes (9): name, import, password, url, username, spring, application, config (+1 more)

### Community 33 - "Chi tiết quyết định"
Cohesion: 0.13
Nodes (15): 10. Interbank settlement, timeout, reversal and reconciliation, 11. Production external secret store and workload identity, 1. External interbank network / provider / protocol, 2. Customer managing branch, 3. Approval policy snapshot, 4. API Gateway technology, 5. Identity Provider, 6. Event broker (+7 more)

### Community 34 - "Implementation Plan: Provider-Neutral Interbank Transfer"
Cohesion: 0.12
Nodes (17): Applied Guidelines, Complexity Tracking, Constitution Check, Deferred Decisions, Implementation Plan: Provider-Neutral Interbank Transfer, Implementation Steps, Project Structure, Requirement Mapping (+9 more)

### Community 35 - "Decisions"
Cohesion: 0.14
Nodes (14): 1. Identity Provider, 2. Customer managing branch, 3. Organization-to-Party mapping, 4. Customer Party link, 5. PII duplicate policy, 6. Authorization, 7. Idempotency, 8. Audit (+6 more)

### Community 36 - "API Contracts"
Cohesion: 0.13
Nodes (15): Account, API Contracts, Approval — Corporate core, Audit, Authentication — Identity & Access, Conventions, Corporate, Corporate Transfer Approval Enforcement (+7 more)

### Community 37 - "compilerOptions"
Cohesion: 0.11
Nodes (18): compilerOptions, allowJs, esModuleInterop, incremental, isolatedModules, jsx, lib, module (+10 more)

### Community 38 - "Feature Specification: Corporate Approval Core"
Cohesion: 0.14
Nodes (13): Assumptions, Edge Cases, Feature Specification: Corporate Approval Core, Functional Requirements, Key Entities, Measurable Outcomes, Requirements, Scope Baseline (+5 more)

### Community 39 - "Banking Clone — Kiến trúc hệ thống"
Cohesion: 0.15
Nodes (13): Banking Clone — Kiến trúc hệ thống, Bounded Contexts / Context Map, Component Diagram, Deployment Diagram, Deployment Strategy, Giao tiếp nội bộ và bên ngoài, Liên kết liên quan, Nguyên tắc kiến trúc (+5 more)

### Community 40 - "Phase 2 — Identity, Party, Corporate and Branch"
Cohesion: 0.09
Nodes (22): 2.1 — Chốt contract và domain gate, 2.2 — Identity & Access, 2.3 — Party / Customer, 2.4 — Corporate, 2.5 — Branch, 2.6 — Authorization và tích hợp cross-service, 2.7 — Audit foundation, 2.8 — CI và kiểm thử Phase 2 (+14 more)

### Community 41 - "02 — Codebase Clean-Layer Architecture Roadmap"
Cohesion: 0.13
Nodes (15): 02 — Codebase Clean-Layer Architecture Roadmap, 1.1 Repository shape and technology, 1.3 Cross-cutting behavior that must not be flattened, 1.4 Current package map and proposed direction, 1. Current-state audit, 2. Refactoring rules and scope boundaries, 3. Phased task plan, 4. Per-service class disposition (+7 more)

### Community 42 - "Business Rules"
Cohesion: 0.17
Nodes (12): Account, Branch, Business Rules, Corporate Approval, Currency, Idempotency and audit, Identity, authorization and customer data, Interbank transfer — design constraints (+4 more)

### Community 43 - "Feature Specification: Provider-Neutral Interbank Transfer"
Cohesion: 0.12
Nodes (16): Assumptions, Constitution Alignment, Edge Cases, Feature Specification: Provider-Neutral Interbank Transfer, Functional Requirements, Key Entities, Measurable Outcomes, NEEDS CLARIFICATION (+8 more)

### Community 44 - "PROJECT_ROADMAP.md"
Cohesion: 0.18
Nodes (10): Critical dependencies and open decisions, Các phase, Mục tiêu dự án, Phase 0, Phase 1, Phase 2, Phase 8, Phases 0-2 (+2 more)

### Community 45 - "containers"
Cohesion: 0.06
Nodes (37): env, envFrom, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe (+29 more)

### Community 46 - "batch-report.yaml"
Cohesion: 0.18
Nodes (10): batch_id, blocked_tasks, completed_tasks, errors, protocol_violation, artifact, used_for, upstream_artifacts_consumed (+2 more)

### Community 47 - "files_changed"
Cohesion: 0.06
Nodes (34): batch_id, blocked_tasks, completed_tasks, files_changed, T004, T005, T006, T007 (+26 more)

### Community 48 - "Implementation Plan: Corporate Approval Core"
Cohesion: 0.11
Nodes (18): Applied Guidelines, Complexity Tracking, Constitution Check, Deferred: Transfer enforcement and financial execution, Implementation Plan: Corporate Approval Core, Implementation Steps, Project Structure, Requirement Mapping (+10 more)

### Community 49 - "org.springframework.boot.autoconfigure.SpringBootApplication"
Cohesion: 0.09
Nodes (15): AccountServiceApplication, AccountPartyClientProperties, ApiDocsServiceApplication, ApiDocsConfiguration, AuditServiceApplication, BranchServiceApplication, CorporateServiceApplication, IdentityProvisionerApplication (+7 more)

### Community 50 - "corporate-service/src/main/resources/application.yml"
Cohesion: 0.22
Nodes (8): corporate, console, logging, structured, server, port, shutdown, format

### Community 51 - "spring"
Cohesion: 0.15
Nodes (13): name, import, password, url, username, enabled, oauth2, spring (+5 more)

### Community 52 - "Service Template"
Cohesion: 0.22
Nodes (9): Baseline, Build and run in local Kubernetes, Build and test, Configuration and secrets, Database ownership proof, Logging and local observability, Reliability foundation proof, Run locally (+1 more)

### Community 53 - "BranchStatus"
Cohesion: 0.25
Nodes (5): BranchPage, BranchResponse, BranchStatus, ACTIVE, INACTIVE

### Community 54 - "AccountEndpointIntegrationTests"
Cohesion: 0.14
Nodes (8): IdentityGrant, IdentityPrincipal, PartyReference, CreateAccountRequest, RetailSeedAccountRequest, AccountAuthorizationServiceTests, AccountEndpointIntegrationTests, AccountStateResponse

### Community 55 - "Phase 2 — Decision Gate"
Cohesion: 0.25
Nodes (8): API and event scope — exact contracts remain open, Approved authorization principal boundary, Approved first-slice domain contract, Confirmed constraints, Gate outcome, Phase 2 — Decision Gate, Purpose, Remaining OPEN implementation details

### Community 56 - "payment-service/src/main/resources/application.yml"
Cohesion: 0.05
Nodes (37): name, import, password, url, username, health, web, include (+29 more)

### Community 57 - "audit-service/src/main/resources/application.yml"
Cohesion: 0.06
Nodes (33): name, audit, security, import, password, url, username, health (+25 more)

### Community 58 - "security"
Cohesion: 0.18
Nodes (11): security, audience, identity-client-id, identity-client-secret, identity-service-base-url, issuer-uri, jwk-set-uri, party-client-id (+3 more)

### Community 59 - "ADR-001: Microservices Architecture"
Cohesion: 0.33
Nodes (6): ADR-001: Microservices Architecture, Alternatives, Consequences, Context, Decision, Dependencies

### Community 60 - "ADR-005: VND Only"
Cohesion: 0.33
Nodes (6): ADR-005: VND Only, Alternatives, Consequences, Context, Decision, Dependencies

### Community 61 - "ADR-006: Internal + Interbank Transfer"
Cohesion: 0.33
Nodes (6): ADR-006: Internal + Interbank Transfer, Alternatives, Consequences, Context, Decision, Dependencies

### Community 62 - "ADR-008: Loan Excluded from MVP"
Cohesion: 0.33
Nodes (6): ADR-008: Loan Excluded from MVP, Alternatives, Consequences, Context, Decision, Dependencies

### Community 63 - "interbank-transfer/checkpoints/tasks-to-impl.yaml"
Cohesion: 0.18
Nodes (10): blocked_tasks, completed_tasks, metadata, generated, source_plan, validation, blocking_issues, passed (+2 more)

### Community 64 - "files_changed"
Cohesion: 0.22
Nodes (9): files_changed, T005, T011, change_type, description, file, change_type, description (+1 more)

### Community 65 - "client"
Cohesion: 0.18
Nodes (11): provider, registration, token-uri, client, authorization-grant-type, client-id, client-secret, provider (+3 more)

### Community 66 - "health"
Cohesion: 0.29
Nodes (7): health, readiness, group, probes, show-details, enabled, include

### Community 67 - "Identity Provisioner PostgreSQL Role Audit"
Cohesion: 0.13
Nodes (15): `10-create-service-roles.sh`, 10. Evidence provenance, 1. Executive summary, 2. Root cause and role creation lifecycle, 3. Docker initialization analysis, 4. Password configuration flow, 5. Runtime privileges and least privilege, 6. Flyway dependency and compatibility analysis (+7 more)

### Community 68 - "package.json"
Cohesion: 0.08
Nodes (29): eslintConfig, dependencies, next@16.4.6, react@19.3.0, react-dom@19.3.0, devDependencies, eslint@^9, eslint-config-next@16.4.6 (+21 more)

### Community 69 - "spring"
Cohesion: 0.17
Nodes (12): name, password, url, username, fail-on-unknown-properties, enabled, deserialization, spring (+4 more)

### Community 71 - "ADR-003: Multi-channel Banking"
Cohesion: 0.33
Nodes (6): ADR-003: Multi-channel Banking, Alternatives, Consequences, Context, Decision, Dependencies

### Community 72 - "ADR-004: Shared PostgreSQL, Schema-per-service"
Cohesion: 0.33
Nodes (6): ADR-004: Shared PostgreSQL, Schema-per-service, Alternatives, Consequences, Context, Decision, Dependencies

### Community 73 - "notification-unread-badge/checkpoints/plan-to-tasks.yaml"
Cohesion: 0.06
Nodes (31): description, item_id, tasks, metadata, generated, source_plan, target_tasks, missing_plan_items (+23 more)

### Community 74 - "ADR-009: Multi-branch Banking"
Cohesion: 0.33
Nodes (6): ADR-009: Multi-branch Banking, Alternatives, Consequences, Context, Decision, Dependencies

### Community 75 - "ADR-011: Phase-based Configuration and Secret Management"
Cohesion: 0.25
Nodes (8): ADR-011: Phase-based Configuration and Secret Management, Alternatives, Consequences, Context, Decision, Dependencies, Phase 1 — Local development, Phase 2 — Production

### Community 76 - "T012"
Cohesion: 0.29
Nodes (7): command, failed, failures, passed, skipped, test_results, T012

### Community 77 - "Logical ERD — Banking Clone"
Cohesion: 0.33
Nodes (6): Database boundaries, Entity and constraint proposal, Key constraints and unresolved details, Logical ERD — Banking Clone, Logical relationships, Ownership and access

### Community 78 - "T013"
Cohesion: 0.33
Nodes (6): command, failed, failures, passed, skipped, T013

### Community 79 - "transfer-api.ts"
Cohesion: 0.17
Nodes (22): Branch, POST(), response(), GET(), response(), POST(), POST(), GET() (+14 more)

### Community 80 - "management"
Cohesion: 0.33
Nodes (6): web, include, management, endpoint, endpoints, exposure

### Community 81 - "files_changed"
Cohesion: 0.10
Nodes (21): files_changed, T003, T004, T005, T007, T008, change_type, description (+13 more)

### Community 83 - "Event Contracts"
Cohesion: 0.40
Nodes (5): Delivery, retry and deduplication, Envelope chung, Event catalog, Event Contracts, Event-specific notes

### Community 84 - "traceability"
Cohesion: 0.33
Nodes (6): traceability, files, plan_item, requirement, status, task

### Community 93 - "T012"
Cohesion: 0.40
Nodes (5): evidence_mapping, T012, evidence, output, upstream

### Community 94 - "T003"
Cohesion: 0.50
Nodes (4): T003, change_type, description, file

### Community 95 - "T004"
Cohesion: 0.50
Nodes (4): T004, change_type, description, file

### Community 96 - "containers"
Cohesion: 0.05
Nodes (45): env, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe, securityContext (+37 more)

### Community 97 - "T006"
Cohesion: 0.50
Nodes (4): T006, change_type, description, file

### Community 98 - "T007"
Cohesion: 0.50
Nodes (4): T007, change_type, description, file

### Community 99 - "T008"
Cohesion: 0.50
Nodes (4): T008, change_type, description, file

### Community 100 - "T012"
Cohesion: 0.50
Nodes (4): T012, change_type, description, file

### Community 101 - "T014"
Cohesion: 0.50
Nodes (4): T014, change_type, description, file

### Community 102 - "org.springframework.transaction.annotation.Transactional"
Cohesion: 0.20
Nodes (3): DeliveryDispatch, JdbcNotificationRepository, NotificationNotFoundException

### Community 103 - "Implementation Plan: Retail Customer Account List"
Cohesion: 0.04
Nodes (44): Applied Guidelines, Complexity Tracking, Constitution Check, Implementation Plan: Retail Customer Account List, Implementation Steps, Phase 1 — Foundational, Phase 1 — Foundational: Account-owned secure list endpoint, Phase 2 — User Story 1 (P1): View my accounts (+36 more)

### Community 105 - "validation"
Cohesion: 0.17
Nodes (11): mapping, plan_item, tasks, metadata, generated, source_plan, validation, passed (+3 more)

### Community 106 - "metadata"
Cohesion: 0.17
Nodes (11): mapping, plan_items, requirement, metadata, feature, generated, source_spec, validation (+3 more)

### Community 107 - "containers"
Cohesion: 0.06
Nodes (37): env, envFrom, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe (+29 more)

### Community 108 - "IdentityProvisionerCli"
Cohesion: 0.11
Nodes (12): IdentityProvisionerCli, ApplyCommand, ApproveCommand, DryRunCommand, GetCommand, RetailSeedCommand, RetailSeedCompleteCommand, RetailSeedPrepareCommand (+4 more)

### Community 109 - "api-documentation/checkpoints/batch-report.yaml"
Cohesion: 0.07
Nodes (27): command, failed, passed, skipped, batch_id, blocked_tasks, completed_tasks, endpoint_probes (+19 more)

### Community 110 - "Centralized API Documentation Repository Audit"
Cohesion: 0.14
Nodes (12): 10. Dependency compatibility, 11. Blockers and unresolved decisions, 13. Audit conclusion, 1. Service inventory, 2. Technology stack, 4. Existing Springdoc / Swagger / OpenAPI, 5. API Gateway and routing, 6. Authentication and authorization (+4 more)

### Community 111 - "OidcKeycloakAdminClient"
Cohesion: 0.11
Nodes (12): Add a microservice, API Documentation, Authenticate in Swagger UI, Kubernetes local, Local development, Troubleshooting, ApiDocsProperties, OpenApiProxyController (+4 more)

### Community 112 - "Migration Summary Report"
Cohesion: 0.13
Nodes (13): Checkpoint Validation Summary, Consistency, Constitution Compliance, End-to-End Traceability Matrix, Findings, Metrics Summary, Migration Summary Report, Testing Evidence (+5 more)

### Community 113 - "retail-account-list/checkpoints/plan-to-tasks.yaml"
Cohesion: 0.06
Nodes (32): description, item_id, notes, tasks, metadata, generated, source_plan, target_tasks (+24 more)

### Community 114 - "traceability"
Cohesion: 0.29
Nodes (6): traceability, files, plan_items, requirement, status, tasks

### Community 115 - "Smoke Test Verdict"
Cohesion: 0.33
Nodes (5): Command, Coverage warning, Deferred scope, Evidence, Smoke Test Verdict

### Community 116 - "summary"
Cohesion: 0.09
Nodes (21): item_id, tasks, metadata, generated, source_plan, missing_plan_items, orphan_tasks, phases (+13 more)

### Community 117 - "Decisions"
Cohesion: 0.33
Nodes (5): Decisions, Interbank Transfer Research, Outcome safety, Scope decision, Unresolved Clarifications

### Community 118 - "Centralized API Documentation Implementation Plan"
Cohesion: 0.14
Nodes (14): 10. Acceptance criteria, 11. Blockers and decisions requiring approval, 12. Current implementation status, 1. Architecture decision, 2. Service scope, 3. Required dependencies, 5. Files and modules, 7. Task dependencies (+6 more)

### Community 119 - "Requirements Quality Checklist"
Cohesion: 0.33
Nodes (5): Completeness, Constitution Alignment, Requirement ID Coverage, Requirements Quality Checklist, Testability

### Community 120 - ".createValidated"
Cohesion: 0.15
Nodes (4): DuplicateAccountException, IdempotencyConflictException, IdempotencyInProgressException, AccountRepository

### Community 122 - "channels-operations/checkpoints/tasks-to-impl.yaml"
Cohesion: 0.20
Nodes (9): blocked_tasks, completed_tasks, metadata, generated, source_plan, validation, blocking_issues, passed (+1 more)

### Community 123 - "notification-service/src/main/resources/application.yml"
Cohesion: 0.22
Nodes (8): web, include, management, endpoint, endpoints, server, port, exposure

### Community 124 - "ReportingAuthorizationService"
Cohesion: 0.22
Nodes (7): ReportingAuthorizationService, ExportJob, ExportRequest, ReportRequest, ReportResponse, ReportingController, ReportingAuthorizationServiceTests

### Community 125 - "notification-unread-badge/checkpoints/spec-to-plan.yaml"
Cohesion: 0.07
Nodes (26): description, item_id, metadata, generated, scope, source_spec, target_plan, missing_requirements (+18 more)

### Community 126 - "6. Implementation tasks"
Cohesion: 0.17
Nodes (12): 6. Implementation tasks, T001 — Add dependency management, T002 — Add per-service OpenAPI configuration, T003 — Add JWT bearer documentation, T004 — Create the docs service, T005 — Configure local and Kubernetes-local access, T006 — Add CORS policy, T007 — Add OpenAPI contract tests (+4 more)

### Community 127 - "spring"
Cohesion: 0.17
Nodes (12): name, import, password, url, username, default-schema, schemas, spring (+4 more)

### Community 128 - "ref_node_assert"
Cohesion: 0.18
Nodes (6): getIdentityAccessSummary(), createKeycloakLogoutUrl(), isKeycloakLogoutUrl(), navigation, realm, realmUrl

### Community 129 - "spring"
Cohesion: 0.07
Nodes (27): name, import, password, url, username, health, web, include (+19 more)

### Community 130 - "retail-account-list/checkpoints/spec-to-plan.yaml"
Cohesion: 0.07
Nodes (26): description, item_id, metadata, generated, source_spec, target_plan, missing_requirements, orphan_plan_items (+18 more)

### Community 131 - "3. Existing endpoint inventory"
Cohesion: 0.20
Nodes (10): 3. Existing endpoint inventory, Account, Audit, Branch, Corporate, Identity, Ledger, Party (+2 more)

### Community 132 - "User Access and Administration UI Plan"
Cohesion: 0.11
Nodes (18): Approved defaults and remaining technical proposals, Approved direction, Approved provisioning-tool baseline — first API and CLI slice implemented; lifecycle details OPEN, Components and trust boundaries, Current baseline, Dependencies and references, Private interface contract — initial provisioning slice implemented; lifecycle extension pending, Proposed operator flow (+10 more)

### Community 133 - "ProvisioningService.java"
Cohesion: 0.09
Nodes (6): ApprovalRequestNotFoundException, PaymentStatus, FAILED, PENDING_SUBMISSION, SETTLED, UNRESOLVED

### Community 135 - "reporting-service/src/main/resources/application.yml"
Cohesion: 0.06
Nodes (33): name, import, password, url, username, health, web, include (+25 more)

### Community 136 - "channels-operations/checkpoints/spec-to-plan.yaml"
Cohesion: 0.11
Nodes (18): metadata, generated, source_spec, target_plan, missing_requirements, orphan_plan_items, requirements, plan_items (+10 more)

### Community 137 - "Phase 4 - Retail Internal Transfer va Teller"
Cohesion: 0.40
Nodes (4): Acceptance, API, Phase 4 - Retail Internal Transfer va Teller, Scope

### Community 138 - "postgres"
Cohesion: 0.15
Nodes (11): name, image, ports, restart, volumes, services, postgres, volumes (+3 more)

### Community 139 - "org.springframework.boot.context.properties.ConfigurationProperties"
Cohesion: 0.07
Nodes (7): AccountSecurityProperties, IdentityClientProperties, AuditSecurityProperties, BranchSecurityProperties, PartySecurityProperties, PaymentSecurityProperties, TransferSecurityProperties

### Community 140 - "Implementation Plan: Channels, Audit, Notification and Reporting"
Cohesion: 0.11
Nodes (18): Applied Guidelines, Constitution Check, Deferred Decisions, Execution Sequence, Implementation Plan: Channels, Audit, Notification and Reporting, Implementation Steps, Project Structure, Requirement Mapping (+10 more)

### Community 141 - "services"
Cohesion: 0.05
Nodes (38): api-docs, services, name, import, health, web, include, readiness (+30 more)

### Community 142 - "summary"
Cohesion: 0.06
Nodes (32): changes, file, files_changed, metadata, generated, last_updated, source_tasks, summary (+24 more)

### Community 143 - "org.junit.jupiter.api.BeforeEach"
Cohesion: 0.06
Nodes (7): AuditRepositoryIntegrationTests, LedgerEndpointIntegrationTests, NotificationServiceApplication, TransferFailedKafkaIntegrationTests, NotificationRepositoryIntegrationTests, PaymentRepositoryIntegrationTests, TransferRepositoryIntegrationTests

### Community 144 - "environment"
Cohesion: 0.07
Nodes (28): ACCOUNT_SERVICE_APP_PASSWORD, ACCOUNT_SERVICE_MIGRATOR_PASSWORD, AUDIT_SERVICE_APP_PASSWORD, AUDIT_SERVICE_MIGRATOR_PASSWORD, BRANCH_SERVICE_APP_PASSWORD, BRANCH_SERVICE_MIGRATOR_PASSWORD, CORPORATE_SERVICE_APP_PASSWORD, CORPORATE_SERVICE_MIGRATOR_PASSWORD (+20 more)

### Community 146 - "Phase 6 - Provider-Neutral Interbank Transfer"
Cohesion: 0.40
Nodes (4): Acceptance, API, Phase 6 - Provider-Neutral Interbank Transfer, Sandbox scope

### Community 148 - "Banking Clone — Architecture Document"
Cohesion: 0.67
Nodes (3): Banking Clone — Architecture Document, Hoàn tất tài liệu thiết kế, Khảo sát và kiểm tra

### Community 149 - "Phase 7 Spec-Level Research"
Cohesion: 0.29
Nodes (6): Approved scoped extension: TransferFailed in-app notification, Decision: Keep Phase 7 provider-neutral, Open clarification: API Gateway, Open clarification: event broker, Open clarification: notification provider, Phase 7 Spec-Level Research

### Community 150 - "ADR-007: Configurable Corporate Approval"
Cohesion: 0.33
Nodes (6): ADR-007: Configurable Corporate Approval, Alternatives, Consequences, Context, Decision, Dependencies

### Community 151 - "Phase 3 - Account va Ledger"
Cohesion: 0.40
Nodes (4): Acceptance, API, Pham vi, Phase 3 - Account va Ledger

### Community 152 - "Requirements Quality Checklist"
Cohesion: 0.33
Nodes (5): Completeness, Constitution Alignment, Requirement ID Coverage, Requirements Quality Checklist, Testability

### Community 153 - "8. Testing strategy"
Cohesion: 0.33
Nodes (6): 8. Testing strategy, Centralized checks, Dependency and build checks, Docker/Kubernetes checks, Per-service checks, Security checks

### Community 157 - "NotificationStatus"
Cohesion: 0.16
Nodes (9): NotificationDeliveryPort, DeliveryResult, NotificationStatus, DELIVERED, FAILED, REQUESTED, UNRESOLVED, MockNotificationDeliveryAdapter (+1 more)

### Community 158 - "containers"
Cohesion: 0.06
Nodes (37): env, envFrom, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe (+29 more)

### Community 159 - "12. Recommended Phase 2 decision options"
Cohesion: 0.50
Nodes (4): 12. Recommended Phase 2 decision options, Option A — Minimal centralized local aggregator, Option B — Static Swagger UI in an existing developer/service template, Option C — Per-service Swagger UI only

### Community 160 - "4. Required configuration"
Cohesion: 0.50
Nodes (4): 4. Required configuration, Central docs service, Per microservice, Security

### Community 161 - "files_changed"
Cohesion: 0.09
Nodes (23): files_changed, T001, T002, T003, T004, T005, T006, T007 (+15 more)

### Community 162 - "RetailTransferService.java"
Cohesion: 0.26
Nodes (3): RetailTransferRepository, RetailIdempotencyRecord, RetailTransferService

### Community 163 - "ReportingRepository"
Cohesion: 0.15
Nodes (4): ReportingRepository, ReportingService, JdbcReportingRepository, ReportingServiceTests

### Community 164 - "T001"
Cohesion: 0.11
Nodes (19): command, failed, failures, passed, skipped, command, failed, failures (+11 more)

### Community 165 - "summary"
Cohesion: 0.09
Nodes (22): item_id, tasks, metadata, generated, source_plan, target_tasks, missing_plan_items, orphan_tasks (+14 more)

### Community 167 - "ApprovalPolicyService"
Cohesion: 0.13
Nodes (7): ApprovalPolicyService, ApprovalPolicyConflictException, ApprovalPolicyNotFoundException, InvalidApprovalPolicyException, ApprovalPolicyLevel, ApprovalPolicyResponse, ApprovalPolicyController

### Community 168 - "validation"
Cohesion: 0.18
Nodes (10): blocked_tasks, completed_tasks, metadata, generated, source_plan, validation, blocking_issues, passed (+2 more)

### Community 169 - "Centralized API Documentation Implementation Report"
Cohesion: 0.22
Nodes (8): Centralized API Documentation Implementation Report, Documentation URLs, Implemented components, Modified modules, Remaining limitations, Rollback, Security considerations, Tests executed

### Community 170 - "Implementation Plan: Production Readiness"
Cohesion: 0.12
Nodes (16): Applied Guidelines, Constitution Check, Deferred Decisions, Implementation Plan: Production Readiness, Implementation Steps, Project Structure, Requirement Mapping, Step 1: Release and CI gate (+8 more)

### Community 171 - "DeviceAuthorizationClient"
Cohesion: 0.17
Nodes (3): DeviceAuthorizationClient, DeviceCode, Sleeper

### Community 172 - "Phase 7 - Channels, Audit, Notification and Reporting"
Cohesion: 0.15
Nodes (10): Acceptance, API, Central API Documentation, Deferred Work, Existing Audit API, Phase 7 - Channels, Audit, Notification and Reporting, Planned Notification API, Planned Reporting API (+2 more)

### Community 173 - "channels-operations/checkpoints/batch-report.yaml"
Cohesion: 0.25
Nodes (7): batch_id, blocked_tasks, completed_tasks, protocol_violation, warnings, message, severity

### Community 174 - "production-readiness/checkpoints/spec-to-plan.yaml"
Cohesion: 0.10
Nodes (19): metadata, generated, source_spec, target_plan, missing_requirements, orphan_plan_items, items, requirements (+11 more)

### Community 176 - ".requireRetailSubmit"
Cohesion: 0.18
Nodes (5): ChannelAuthorizationService, IdentityPrincipalClient, IdentityPrincipal, Grant, ChannelAuthorizationServiceTests

### Community 177 - "retail-transfer-authorization/checkpoints/plan-to-tasks.yaml"
Cohesion: 0.07
Nodes (27): item_id, tasks, metadata, generated, source_plan, target_tasks, missing_plan_items, orphan_tasks (+19 more)

### Community 178 - "RetailTransferRecord"
Cohesion: 0.18
Nodes (3): RetailTransferRecord, LedgerExecutionClient, LedgerOperationResponse

### Community 179 - "org.springframework.security.oauth2.jwt.Jwt"
Cohesion: 0.07
Nodes (17): AccountAuthorizationService, AuditAuthorizationService, AuditRecord, AuditRecordRequest, AuditController, ApprovalDecisionResponse, ApprovalHistoryResponse, ApprovalRequestResponse (+9 more)

### Community 180 - "Service postgres"
Cohesion: 0.12
Nodes (22): Service postgres, Service keycloak, Service kafka, name, name, port, protocol, apiVersion (+14 more)

### Community 181 - "ChannelContext"
Cohesion: 0.40
Nodes (4): ChannelContext, ADMIN, INTERNET_BANKING, TELLER

### Community 184 - "Phase 7 Smoke Test Verdict"
Cohesion: 0.29
Nodes (6): Command, Deduplication Boundaries, Deferred Scope, Evidence, Journey Coverage, Phase 7 Smoke Test Verdict

### Community 185 - "test_results"
Cohesion: 0.40
Nodes (5): command, failed, passed, skipped, audit_service

### Community 186 - "containers"
Cohesion: 0.06
Nodes (37): env, envFrom, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe (+29 more)

### Community 187 - "containers"
Cohesion: 0.06
Nodes (37): env, envFrom, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe (+29 more)

### Community 188 - "validation"
Cohesion: 0.12
Nodes (16): command, tests_failed, tests_passed, tests_skipped, command, failed, passed, command (+8 more)

### Community 189 - "containers"
Cohesion: 0.06
Nodes (37): env, envFrom, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe (+29 more)

### Community 190 - "Bounded Contexts"
Cohesion: 0.14
Nodes (14): 10. Notification, 11. Audit, 12. Reporting, 1. Identity & Access, 2. Party / Customer, 3. Corporate, 4. Branch, 5. Account (+6 more)

### Community 191 - "account_service"
Cohesion: 0.22
Nodes (9): command, failed, passed, skipped, command, result, test_results, account_service (+1 more)

### Community 192 - "notification_service"
Cohesion: 0.40
Nodes (5): command, failed, passed, skipped, notification_service

### Community 193 - "containers"
Cohesion: 0.06
Nodes (37): env, envFrom, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe (+29 more)

### Community 194 - "org.slf4j.Logger"
Cohesion: 0.09
Nodes (7): NotificationDeliveryDispatcher, PaymentSubmissionDispatcher, TransferEventOutboxRepository, OutboxEvent, TransferFailedEventPublisher, JdbcTransferEventOutboxRepository, TransferFailedEventPublisherTests

### Community 196 - "containers"
Cohesion: 0.06
Nodes (37): env, envFrom, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe (+29 more)

### Community 197 - "OidcIdentityPrincipalClient"
Cohesion: 0.19
Nodes (6): IdentityPrincipalReference, IdentityPrincipalClient, OidcIdentityPrincipalClient, IdentityServiceUnavailableException, PrincipalResolveRequest, PartySeedResponse

### Community 198 - "containers"
Cohesion: 0.06
Nodes (37): env, envFrom, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe (+29 more)

### Community 199 - "reporting_service"
Cohesion: 0.40
Nodes (5): command, failed, passed, skipped, reporting_service

### Community 201 - "transfer_service"
Cohesion: 0.40
Nodes (5): transfer_service, command, failed, passed, skipped

### Community 202 - "workspace"
Cohesion: 0.40
Nodes (5): workspace, command, failed, passed, skipped

### Community 203 - "Kubernetes Deployment Catalog"
Cohesion: 0.29
Nodes (6): Deploy locally, Kubernetes Deployment Catalog, Local prerequisites, Runtime prerequisites, Secret references, Service inventory

### Community 204 - "containers"
Cohesion: 0.06
Nodes (37): env, envFrom, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe (+29 more)

### Community 205 - "containers"
Cohesion: 0.06
Nodes (36): env, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe, securityContext (+28 more)

### Community 206 - "containers"
Cohesion: 0.06
Nodes (37): env, envFrom, image, imagePullPolicy, livenessProbe, name, ports, readinessProbe (+29 more)

### Community 207 - "CorporateExceptionHandler.java"
Cohesion: 0.13
Nodes (8): OrganizationService, DuplicateOrganizationPartyException, InvalidOrganizationException, OrganizationNotFoundException, OrganizationRepository, OrganizationResponse, JdbcOrganizationRepository, OrganizationController

### Community 209 - "data"
Cohesion: 0.08
Nodes (25): apiVersion, data, ACCOUNT_OPENAPI_URL, AUDIT_OPENAPI_URL, BRANCH_OPENAPI_URL, CORPORATE_APPROVAL_BASE_URL, CORPORATE_OPENAPI_URL, IDENTITY_OPENAPI_URL (+17 more)

### Community 210 - "ProvisioningRepository"
Cohesion: 0.14
Nodes (7): ProvisioningRepository, Assignment, Operator, RoleVersion, StoredRequest, SubmissionResult, Target

### Community 211 - "environment"
Cohesion: 0.22
Nodes (9): KC_BOOTSTRAP_ADMIN_PASSWORD, KC_BOOTSTRAP_ADMIN_USERNAME, KC_DB, KC_DB_PASSWORD, KC_DB_URL, KC_DB_USERNAME, KC_HEALTH_ENABLED, KC_HOSTNAME (+1 more)

### Community 212 - "keycloak"
Cohesion: 0.22
Nodes (9): postgres, command, depends_on, image, ports, restart, volumes, condition (+1 more)

### Community 213 - "retail-transfer-authorization/checkpoints/spec-to-plan.yaml"
Cohesion: 0.09
Nodes (22): item_id, metadata, generated, source_spec, target_plan, missing_requirements, orphan_plan_items, items (+14 more)

### Community 215 - "healthcheck"
Cohesion: 0.46
Nodes (8): interval, retries, start_period, test, timeout, healthcheck, healthcheck, healthcheck

### Community 216 - "CORPORATE-CANONICAL-IDENTITY"
Cohesion: 0.29
Nodes (7): command, failed, failures, passed, skipped, test_results, CORPORATE-CANONICAL-IDENTITY

### Community 217 - "identity-response.mjs"
Cohesion: 0.16
Nodes (10): IdentityAccessSummary, IdentityLookup, requestIdentityPrincipal(), identityEndpoint(), loadCurrentPrincipal(), isGrant(), isRecord(), parseIdentityPrincipal() (+2 more)

### Community 219 - "account"
Cohesion: 0.29
Nodes (6): account, identity, security, allow-http, base-url, allow-http

### Community 220 - "kustomization.yaml"
Cohesion: 0.50
Nodes (3): apiVersion, kind, resources

### Community 222 - "production-readiness/checkpoints/batch-report.yaml"
Cohesion: 0.25
Nodes (7): batch_id, blocked_tasks, completed_tasks, protocol_violation, warnings, message, severity

### Community 223 - "account"
Cohesion: 0.29
Nodes (6): account, identity, security, allow-http, base-url, allow-http

### Community 224 - "audit"
Cohesion: 0.50
Nodes (3): audit, security, allow-http

### Community 226 - "api_docs_module"
Cohesion: 0.40
Nodes (5): command, failed, passed, skipped, api_docs_module

### Community 227 - "docker_images"
Cohesion: 0.40
Nodes (5): command, failed, passed, skipped, docker_images

### Community 228 - "focused_log_redaction"
Cohesion: 0.40
Nodes (5): command, failed, passed, skipped, focused_log_redaction

### Community 229 - "CURRENT_STATUS.md"
Cohesion: 0.29
Nodes (6): Blockers, Completed evidence, Current phase, Current task, Incomplete work, Working tree

### Community 230 - "test_results"
Cohesion: 0.15
Nodes (13): command, failed, passed, reason, skipped, status, test_results, kubernetes_manifests (+5 more)

### Community 231 - "workspace"
Cohesion: 0.40
Nodes (5): workspace, command, failed, passed, skipped

### Community 232 - "audit"
Cohesion: 0.50
Nodes (3): audit, security, allow-http

### Community 234 - "module_counts"
Cohesion: 0.14
Nodes (14): account-service, api-docs-service, audit-service, branch-service, corporate-service, identity-service, ledger-service, notification-service (+6 more)

### Community 235 - "production-readiness/checkpoints/tasks-to-impl.yaml"
Cohesion: 0.14
Nodes (12): Not verified or blocked, Phase 8 Smoke Test Verdict, Release decision, Verified, blocked_reasons, T023, blocked_tasks, completed_tasks (+4 more)

### Community 236 - "module_counts"
Cohesion: 0.14
Nodes (14): module_counts, account-service, api-docs-service, audit-service, branch-service, corporate-service, identity-service, ledger-service (+6 more)

### Community 237 - "Identity Provisioner PostgreSQL Role Remediation Plan"
Cohesion: 0.13
Nodes (12): 10-create-service-roles.sh script, 10. Risks and safeguards, 1. Confirmed problem statement, 2. Root cause and contributing factors, 3. Remediation options, 4. Safest remediation for the existing PostgreSQL volume, 5. Exact execution sequence, 6. Validation SQL (+4 more)

### Community 239 - "branch"
Cohesion: 0.50
Nodes (3): branch, security, allow-http

### Community 240 - "ledger_service"
Cohesion: 0.40
Nodes (5): command, failed, passed, skipped, ledger_service

### Community 241 - "JournalRequest"
Cohesion: 0.19
Nodes (9): EntrySide, CREDIT, DEBIT, JournalEntryRequest, JournalEntryResponse, JournalRequest, JournalResponse, ReversalRequest (+1 more)

### Community 242 - "workspace_smoke"
Cohesion: 0.50
Nodes (4): workspace_smoke, command, failed, passed

### Community 243 - "branch"
Cohesion: 0.50
Nodes (3): branch, security, allow-http

### Community 244 - "corporate"
Cohesion: 0.50
Nodes (3): corporate, security, allow-http

### Community 245 - "org.springframework.http.ResponseEntity"
Cohesion: 0.04
Nodes (27): AccountExceptionHandler, BranchNotFoundException, InvalidPageRequestException, BranchExceptionHandler, ApprovalRequestConflictException, ApprovalRequestValidationException, IneligibleApproverException, MakerCheckerException (+19 more)

### Community 246 - "corporate"
Cohesion: 0.50
Nodes (3): corporate, security, allow-http

### Community 248 - "identity"
Cohesion: 0.50
Nodes (3): identity, security, allow-http

### Community 249 - "identity"
Cohesion: 0.50
Nodes (3): identity, security, allow-http

### Community 250 - "Hướng dẫn hệ thống hiện tại"
Cohesion: 0.13
Nodes (15): 1. Tóm tắt nhanh, 2. Bản đồ thành phần, 3. Service nào chịu trách nhiệm gì?, 4. Đăng nhập, danh tính và quyền: ba khái niệm khác nhau, 5. Dữ liệu nằm ở đâu?, 6.1 Retail Seed local — ví dụ cụ thể về nhiều service phối hợp, 6.2 Đọc account của khách hàng, 6.3 Chuyển tiền nội bộ retail (+7 more)

### Community 252 - "party"
Cohesion: 0.50
Nodes (3): party, security, allow-http

### Community 253 - "Implementation Plan: Notification Unread Badge"
Cohesion: 0.12
Nodes (17): Applied Guidelines, Constitution Check, Dependencies and Execution Order, Implementation Plan: Notification Unread Badge, Implementation Steps, Phase 1: User Story 8 — Customer Sees Unread Notification Count (Priority: P2), Project Structure, Requirement Mapping (+9 more)

### Community 254 - "party"
Cohesion: 0.50
Nodes (3): party, security, allow-http

### Community 255 - "payment"
Cohesion: 0.50
Nodes (3): payment, security, allow-http

### Community 256 - "payment"
Cohesion: 0.50
Nodes (3): payment, security, allow-http

### Community 257 - "reporting"
Cohesion: 0.50
Nodes (3): reporting, security, allow-http

### Community 258 - "JdbcApprovalPolicyRepository"
Cohesion: 0.12
Nodes (4): ApprovalPolicyLevelCommand, ApprovalPolicyRepository, JdbcApprovalPolicyRepository, PolicyBuilder

### Community 259 - "reporting"
Cohesion: 0.50
Nodes (3): reporting, security, allow-http

### Community 260 - "transfer"
Cohesion: 0.22
Nodes (8): base-url, bootstrap-servers, allow-http, spring, kafka, transfer, identity, security

### Community 261 - "transfer"
Cohesion: 0.50
Nodes (3): allow-http, transfer, security

### Community 264 - "BranchService.java"
Cohesion: 0.09
Nodes (8): BranchAuthorizationService, BranchService, DuplicateBranchCodeException, InvalidBranchException, BranchRepository, JdbcBranchRepository, BranchController, CreateBranchRequest

### Community 268 - "Core Banking design system"
Cohesion: 0.22
Nodes (9): Color system, Components, Core Banking design system, Design intent, Responsive and accessibility, Safety boundary, Spacing and surfaces, Typography and numbers (+1 more)

### Community 269 - "ref_node_assert"
Cohesion: 0.13
Nodes (15): IdentityDirectoryLookup, requestIdentityDirectory(), identityDirectoryEndpoint(), IdentityDirectoryQuery, loadIdentityDirectory(), assignmentStatuses, identityStatuses, isAssignment() (+7 more)

### Community 275 - "PRIVATE-IDENTITY-CONTRACT"
Cohesion: 0.22
Nodes (9): evidence_mapping, PRIVATE-IDENTITY-CONTRACT, PRIVATE-PARTY-CONTRACT, evidence, output, upstream, evidence, output (+1 more)

### Community 279 - "PRIVATE-IDENTITY-CONTRACT"
Cohesion: 0.22
Nodes (9): files_changed, PRIVATE-IDENTITY-CONTRACT, PRIVATE-PARTY-CONTRACT, change_type, description, file, change_type, description (+1 more)

### Community 281 - "Corporate Service"
Cohesion: 0.14
Nodes (12): 1.2 Layer and dependency observations, Correlation filter characterization and decision, Payment/Notification boundary analysis and implementation, Phase 3 — Resolve cross-cutting candidates without premature extraction, Symbol-to-caller inventory and retention decisions, Authorization, Build and tests, Corporate Service (+4 more)

### Community 282 - "Phase 8 Release Checklist"
Cohesion: 0.29
Nodes (7): Build and verification, Evidence references, Operations and recovery, Owner approval record, Phase 8 Release Checklist, Release approval, Security and configuration

### Community 283 - "plan/checkpoints/batch-report.yaml"
Cohesion: 0.29
Nodes (6): batch_id, blocked_tasks, completed_tasks, errors, protocol_violation, warnings

### Community 284 - "upstream_artifacts_consumed"
Cohesion: 0.29
Nodes (7): artifact, used_for, artifact, used_for, upstream_artifacts_consumed, PRIVATE-IDENTITY-CONTRACT, PRIVATE-PARTY-CONTRACT

### Community 285 - "PRIVATE-IDENTITY-CONTRACT"
Cohesion: 0.33
Nodes (6): command, failed, failures, passed, skipped, PRIVATE-IDENTITY-CONTRACT

### Community 287 - "Phase 8 - Production Readiness"
Cohesion: 0.17
Nodes (10): Acceptance, Decisions Still Open, Phase 8 - Production Readiness, Scope, Status, Feature Specification: Production Readiness, Functional Requirements, NEEDS CLARIFICATION (+2 more)

### Community 288 - "CURRENT_SYSTEM_GUIDE.vi.md"
Cohesion: 0.08
Nodes (20): Core Banking frontend, Run locally, Validate, Build and tests, Configuration, Container image, Current scope, Database ownership (+12 more)

### Community 289 - "PRIVATE-PARTY-CONTRACT"
Cohesion: 0.33
Nodes (6): command, failed, failures, passed, skipped, PRIVATE-PARTY-CONTRACT

### Community 290 - "traceability"
Cohesion: 0.33
Nodes (6): traceability, files, plan_item, requirement, status, task

### Community 292 - "identity-service"
Cohesion: 0.33
Nodes (6): authorization-grant-type, client-id, client-secret, provider, scope, identity-service

### Community 294 - "LedgerService"
Cohesion: 0.17
Nodes (7): LedgerService, InsufficientFundsException, InvalidJournalException, JournalAlreadyReversedException, JournalNotFoundException, UnbalancedJournalException, LedgerController

### Community 296 - "environment"
Cohesion: 0.11
Nodes (19): CLUSTER_ID, KAFKA_ADVERTISED_LISTENERS, KAFKA_AUTO_CREATE_TOPICS_ENABLE, KAFKA_CONTROLLER_LISTENER_NAMES, KAFKA_CONTROLLER_QUORUM_VOTERS, KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS, KAFKA_INTER_BROKER_LISTENER_NAME, KAFKA_LISTENER_SECURITY_PROTOCOL_MAP (+11 more)

### Community 297 - "T007"
Cohesion: 0.33
Nodes (6): command, failed, failures, passed, skipped, T007

### Community 298 - "frontend-retail-transfer-ui/batch-report.yaml"
Cohesion: 0.12
Nodes (16): batch_id, blocked_tasks, reason, required_task_ids, task_id, completed_tasks, endpoint_probes, method (+8 more)

### Community 299 - "ScopeType"
Cohesion: 0.22
Nodes (7): IdentityPrincipalResponse, ScopedGrant, ScopeType, ACCOUNT, BRANCH, ORGANIZATION, SELF

### Community 300 - "PartyType"
Cohesion: 0.50
Nodes (3): PartyType, INDIVIDUAL, ORGANIZATION

### Community 302 - "ApprovalWorkflowService.java"
Cohesion: 0.16
Nodes (3): ApprovalWorkflowService, OrganizationAuthorizationService, ApprovalRepository

### Community 305 - "org.springframework.context.annotation.Bean"
Cohesion: 0.16
Nodes (8): AccountSecurityConfiguration, AuditSecurityConfiguration, BranchSecurityConfiguration, CorporateSecurityConfiguration, PartySecurityConfiguration, PaymentSecurityConfiguration, ReportingSecurityConfiguration, TransferSecurityConfiguration

### Community 308 - "identity-directory-response.d.mts"
Cohesion: 0.50
Nodes (3): IdentityDirectory, IdentityDirectoryAssignment, IdentityDirectoryUser

### Community 313 - "TransferStatus"
Cohesion: 0.07
Nodes (28): Implementation Steps, Step 1: [Cross-cutting] Normalize requirements and runtime gates, Step 2: [Cross-cutting] Define typed server-side transfer API boundary, Step 3: [G1] Add same-origin Next.js transfer routes, Step 4: [G2] Build transfer page and review flow, Step 5: [G2] Implement confirmation and immutable submit guard, Step 6: [G2] Render backend-confirmed result states, Step 7: [G1] Add reconcile and read polling controls (+20 more)

### Community 315 - "logging"
Cohesion: 0.33
Nodes (6): console, com.banking.platform.identityprovisioner.config, logging, level, structured, format

### Community 316 - "evidence_mapping"
Cohesion: 0.12
Nodes (17): evidence_mapping, T003, T005, T016, T019, evidence, output, upstream (+9 more)

### Community 319 - "Page patterns"
Cohesion: 0.17
Nodes (12): Accounts and transactions, Audit and reporting, Banking workspace shell, Core Banking UI guidelines, Corporate approval, Frontend/API boundary, Interaction and states, Overview (+4 more)

### Community 320 - "consumer"
Cohesion: 0.15
Nodes (13): auto-offset-reset, enable-auto-commit, group-id, key-deserializer, value-deserializer, bootstrap-servers, consumer, listener (+5 more)

### Community 322 - "com.banking.platform.transfer.domain.TransferRecord"
Cohesion: 0.06
Nodes (15): ApprovalEnforcedTransferService, ExecutionAdapter, DeferredExecutionAdapter, TransferRepository, IdempotencyRecord, PaymentSubmissionResponse, SubmitTransferRequest, TransferRecord (+7 more)

### Community 323 - "retail-seed"
Cohesion: 0.13
Nodes (15): retail-seed, account-client-id, account-client-secret, account-service-url, enabled, issuer-uri, keycloak-admin-client-id, keycloak-admin-client-secret (+7 more)

### Community 324 - "JdbcRetailSeedStore"
Cohesion: 0.20
Nodes (4): RetailSeedRun, RetailSeedStateConflictException, JdbcRetailSeedStore, IdentityMapping

### Community 325 - "icon.tsx"
Cohesion: 0.47
Nodes (4): IconName, IconProps, icons, NavigationItem

### Community 326 - "kafka-ui"
Cohesion: 0.18
Nodes (11): kafka, KAFKA_CLUSTERS_0_BOOTSTRAPSERVERS, KAFKA_CLUSTERS_0_NAME, KAFKA_CLUSTERS_0_READONLY, condition, depends_on, environment, image (+3 more)

### Community 327 - "Core Banking product flows"
Cohesion: 0.25
Nodes (7): 1. Customer transfer, 2. Corporate maker-checker, 3. Teller operation, 4. Account and activity review, 5. Audit and reports, Core Banking product flows, Status vocabulary

### Community 328 - "MembershipController"
Cohesion: 0.31
Nodes (4): MandateResponse, MembershipResponse, CreateMandateRequest, MembershipController

### Community 329 - "account-api.test.mjs"
Cohesion: 0.16
Nodes (11): GET(), jsonResponse(), noStoreHeaders, accountEndpoint(), accountStatuses, isRecord(), parseAccountList(), parseAccountSummary() (+3 more)

### Community 331 - "Branch Service"
Cohesion: 0.33
Nodes (5): Authorization claim boundary, Branch Service, Build and tests, Configuration and database, Endpoints

### Community 336 - "T001"
Cohesion: 0.50
Nodes (4): T001, evidence, output, upstream

### Community 339 - "T002"
Cohesion: 0.50
Nodes (4): T002, evidence, output, upstream

### Community 340 - ".create"
Cohesion: 0.05
Nodes (22): Transport-record audit decision, IndividualProfile, PartyService, PartyIdempotencyStore, PartyRepository, UpdatePartyCommand, PartyReferenceResponse, PartyResponse (+14 more)

### Community 341 - "T005"
Cohesion: 0.50
Nodes (4): T005, evidence, output, upstream

### Community 342 - "account"
Cohesion: 0.18
Nodes (11): account, identity, party, security, allow-http, base-url, allow-http, base-url (+3 more)

### Community 344 - "Requirements Quality Checklist"
Cohesion: 0.29
Nodes (6): Completeness, Constitution Alignment, Open Design Items for Planning, Requirement ID Coverage, Requirements Quality Checklist, Testability

### Community 345 - "T006"
Cohesion: 0.50
Nodes (4): T006, evidence, output, upstream

### Community 346 - "org.springframework.web.client.RestClient"
Cohesion: 0.17
Nodes (3): AccountPartyClientConfiguration, CorporatePartyClientConfiguration, RetailSeedClientConfiguration

### Community 348 - "Implementation Plan: Retail Transfer User Interface"
Cohesion: 0.09
Nodes (20): Applied Guidelines, Complexity Tracking, Constitution Check, Implementation Plan: Retail Transfer User Interface, Phase 1 - Setup and contract prerequisites, Phase 2 - Foundational server API proxy, Phase 3 - User Story 1: Submit a retail internal transfer, Phase 4 - User Story 2: Resolve processing outcome (+12 more)

### Community 349 - "T001"
Cohesion: 0.50
Nodes (4): T001, change_type, description, file

### Community 350 - "retail-transfer-authorization/batch-report.yaml"
Cohesion: 0.18
Nodes (10): batch_id, blocked_tasks, completed_tasks, errors, protocol_violation, artifact, used_for, upstream_artifacts_consumed (+2 more)

### Community 351 - "account-service/src/main/resources/application.yml"
Cohesion: 0.22
Nodes (8): web, include, management, endpoint, endpoints, server, port, exposure

### Community 352 - "ADR-013: Identity-Authoritative User Authorization"
Cohesion: 0.40
Nodes (5): ADR-013: Identity-Authoritative User Authorization, Consequences, Context, Decisions, Initial scope

### Community 353 - "T002"
Cohesion: 0.50
Nodes (4): T002, change_type, description, file

### Community 355 - "identity-provisioner/src/main/resources/application.yml"
Cohesion: 0.40
Nodes (4): provisioner, server, port, shutdown

### Community 357 - "org.springframework.security.access.prepost.PreAuthorize"
Cohesion: 0.12
Nodes (9): ProvisioningCommand, ProvisioningPreview, ProvisioningResponse, ProvisioningController, HashRequest, RetailSeedController, IdentityUserDirectoryResponse, IdentityPrincipalController (+1 more)

### Community 358 - "T006"
Cohesion: 0.50
Nodes (4): T006, change_type, description, file

### Community 359 - "client"
Cohesion: 0.29
Nodes (7): provider, registration, token-uri, client, keycloak, oauth2, security

### Community 360 - "health"
Cohesion: 0.29
Nodes (7): health, readiness, group, probes, show-details, enabled, include

### Community 361 - "health"
Cohesion: 0.29
Nodes (7): health, readiness, group, probes, show-details, enabled, include

### Community 365 - "T009"
Cohesion: 0.50
Nodes (4): T009, change_type, description, file

### Community 366 - "management"
Cohesion: 0.33
Nodes (6): web, include, management, endpoint, endpoints, exposure

### Community 367 - "security"
Cohesion: 0.33
Nodes (6): security, allow-http, audience, cli-client-id, issuer-uri, jwk-set-uri

### Community 368 - "party-service"
Cohesion: 0.40
Nodes (5): authorization-grant-type, client-id, client-secret, provider, party-service

### Community 369 - "T010"
Cohesion: 0.50
Nodes (4): T010, change_type, description, file

### Community 370 - "ADR-014: Role, Permission and Identity Grant Framework"
Cohesion: 0.22
Nodes (9): ADR-014: Role, Permission and Identity Grant Framework, Consequences, Context, Corporate approval boundary, Decisions, Implementation boundary, Implemented logical model, Not decided by this ADR (+1 more)

### Community 371 - ".listForParty"
Cohesion: 0.17
Nodes (7): AccountEligibilityResponse, AccountListResponse, AccountStatus, ACTIVE, BLOCKED, CLOSED, AccountSummaryResponse

### Community 372 - "ledger_replay"
Cohesion: 0.40
Nodes (5): command, failed, passed, skipped, ledger_replay

### Community 373 - "Core Business Workflows"
Cohesion: 0.20
Nodes (10): Business Rules & Decision Logic, Business Workflow Sequence, Core Business Workflows, Cross-Service Data Flows, Domain Entities, Primary Workflows, Service-to-Domain Mapping, Source Anchors (+2 more)

### Community 374 - "account-service"
Cohesion: 0.33
Nodes (6): command, failed, failures, passed, skipped, account-service

### Community 376 - "OidcPartySeedClient"
Cohesion: 0.26
Nodes (5): PartySeedClient, PartySeedResult, OidcPartySeedClient, PartySeedRequest, OidcPartySeedClientTests

### Community 377 - "spring"
Cohesion: 0.22
Nodes (9): name, import, password, url, username, spring, application, config (+1 more)

### Community 378 - "summary"
Cohesion: 0.14
Nodes (13): metadata, generated, source_plan, target_tasks, plan_items, item_id, tasks, summary (+5 more)

### Community 379 - "Implementation Plan: Retail Internal Transfer Authorization and Eligibility"
Cohesion: 0.09
Nodes (23): Applied Guidelines, Complexity Tracking, Constitution Check, Implementation Plan: Retail Internal Transfer Authorization and Eligibility, Implementation Steps, Phase 1 — Setup and contracts, Phase 2 — Account eligibility slice, Phase 3 — Ledger sufficiency and reconciliation (+15 more)

### Community 380 - "OrganizationStatus"
Cohesion: 0.50
Nodes (3): OrganizationStatus, ACTIVE, INACTIVE

### Community 381 - "files_changed"
Cohesion: 0.14
Nodes (14): files_changed, T001, T002, T017, T022, change_type, description, file (+6 more)

### Community 382 - "transfer"
Cohesion: 0.22
Nodes (9): base-url, base-url, audience, issuer-uri, jwk-set-uri, transfer, ledger, payment (+1 more)

### Community 384 - "account-service"
Cohesion: 0.15
Nodes (13): command, failed, failures, passed, skipped, test_results, ledger-service, transfer-service (+5 more)

### Community 385 - "T010"
Cohesion: 0.50
Nodes (4): T010, change_type, description, file

### Community 387 - "T019"
Cohesion: 0.50
Nodes (4): T019, change_type, description, file

### Community 388 - "evidence_mapping"
Cohesion: 0.15
Nodes (13): evidence_mapping, T011, T016, T018, evidence, output, upstream, evidence (+5 more)

### Community 390 - "Core Banking frontend implementation standards"
Cohesion: 0.29
Nodes (7): Accessibility and visual consistency, Core Banking frontend implementation standards, Financial UI types, Forms and transaction safety, Rendering and data, Suggested structure, Verification

### Community 392 - "files_changed"
Cohesion: 0.15
Nodes (13): files_changed, T002, T003, T024, change_type, description, file, change_type (+5 more)

### Community 394 - "Identity Provisioner"
Cohesion: 0.33
Nodes (6): Configuration and local run, Current supported slice, Database security and migrations, Existing realm setup (no reset), Identity Provisioner, Private API

### Community 395 - "TransferExceptions"
Cohesion: 0.18
Nodes (5): TransferExceptions, ConflictException, NotFoundException, UnsupportedException, ValidationException

### Community 396 - "transfer-service/src/main/resources/application.yml"
Cohesion: 0.25
Nodes (7): web, include, management, endpoints, server, port, exposure

### Community 397 - "health"
Cohesion: 0.25
Nodes (8): health, readiness, group, probes, show-details, endpoint, enabled, include

### Community 398 - "ADR-002: Retail + Corporate Banking"
Cohesion: 0.33
Nodes (6): ADR-002: Retail + Corporate Banking, Alternatives, Consequences, Context, Decision, Dependencies

### Community 399 - "ADR-010: Phase 1 Technical Baseline"
Cohesion: 0.33
Nodes (6): ADR-010: Phase 1 Technical Baseline, Alternatives, Consequences, Context, Decision, Dependencies

### Community 400 - "summary"
Cohesion: 0.18
Nodes (10): metadata, generated, source, requirements, plan_items, requirement_id, summary, covered_requirements (+2 more)

### Community 401 - "Core Banking frontend"
Cohesion: 0.29
Nodes (7): Banking safety and UX, Core Banking frontend, Product context, Product surfaces, Required preflight, Technical guidance, Visual direction

### Community 402 - "ApprovalPolicyStatus"
Cohesion: 0.40
Nodes (4): ApprovalPolicyStatus, ACTIVE, DRAFT, INACTIVE

### Community 403 - "JdbcApprovalRepository"
Cohesion: 0.16
Nodes (7): JdbcApprovalRepository, IdempotencyRow, PolicyLevelRow, PolicyRow, RequestLockRow, RequestRow, StepRow

### Community 404 - "producer"
Cohesion: 0.25
Nodes (8): bootstrap-servers, producer, acks, key-serializer, properties, value-serializer, max.block.ms, kafka

### Community 405 - "transfer-api-core.d.mts"
Cohesion: 0.40
Nodes (4): RetailTransferCommand, RetailTransferRecord, RetailTransferStatus, TransferApiResult

### Community 407 - "Authorization Data Dictionary"
Cohesion: 0.29
Nodes (7): Authorization Data Dictionary, Corporate authorization boundary, Grant resolution and provenance, Identity schema, Migration and initialization, Permission status inventory, Seeded Role Versions and matrix

### Community 408 - "org.springframework.web.client.RestClient"
Cohesion: 0.08
Nodes (9): IdentityPrincipalClient, OidcPartyReferenceClient, PartyReferenceClient, PartyServiceUnavailableException, OidcPartyReferenceClient, OidcAccountSeedClient, AccountSeedRequest, OidcAccountSeedClientTests (+1 more)

### Community 409 - "upstream_artifacts_consumed"
Cohesion: 0.20
Nodes (10): artifact, used_for, artifact, used_for, artifact, used_for, upstream_artifacts_consumed, T001 (+2 more)

### Community 410 - "AccountServiceTests"
Cohesion: 0.24
Nodes (4): AccountIdempotencyStore, Record, AccountResponse, AccountServiceTests

### Community 413 - "Outbox Backlog, Retry, and Replay Runbook"
Cohesion: 0.29
Nodes (7): Assess a backlog, Controlled replay, Implementation prerequisites, Local/dev startup, Outbox Backlog, Retry, and Replay Runbook, Restore normal delivery, Scope and guardrails

### Community 415 - "traceability"
Cohesion: 0.33
Nodes (6): traceability, files, plan_item, requirement, status, task

### Community 416 - "health"
Cohesion: 0.29
Nodes (7): health, readiness, group, probes, show-details, enabled, include

### Community 417 - "notification"
Cohesion: 0.29
Nodes (7): base-url, notification, identity, outbox, enabled, lease-duration-ms, poll-delay-ms

### Community 418 - "kafka"
Cohesion: 0.29
Nodes (7): dead-letter-topic, enabled, initial-backoff-ms, max-backoff-ms, retry-attempts, topic, kafka

### Community 419 - "AccountSeedResult"
Cohesion: 0.27
Nodes (4): AccountSeedClient, AccountSeedResult, KeycloakAdminClient, KeycloakSeedUser

### Community 420 - "T011"
Cohesion: 0.50
Nodes (4): T011, change_type, description, file

### Community 421 - "T015"
Cohesion: 0.50
Nodes (4): T015, change_type, description, file

### Community 422 - "T016"
Cohesion: 0.50
Nodes (4): T016, change_type, description, file

### Community 423 - "T018"
Cohesion: 0.50
Nodes (4): T018, change_type, description, file

### Community 424 - "T022"
Cohesion: 0.29
Nodes (7): command, failed, failures, passed, skipped, test_results, T022

### Community 425 - "T025"
Cohesion: 0.50
Nodes (4): T025, change_type, description, file

### Community 426 - "notification-service/src/main/resources/application-local.yml"
Cohesion: 0.29
Nodes (6): bootstrap-servers, notification, security, allow-http, spring, kafka

### Community 427 - "ApprovalDecision"
Cohesion: 0.50
Nodes (3): ApprovalDecision, APPROVE, REJECT

### Community 428 - "Research — Retail Internal Transfer Authorization"
Cohesion: 0.33
Nodes (5): Missing feature-spec evidence, Open decisions requiring owner approval, Research — Retail Internal Transfer Authorization, Resolved constraints, Resolved implementation assumptions

### Community 432 - "traceability"
Cohesion: 0.33
Nodes (6): traceability, files, plan_item, requirement, status, task

### Community 433 - "PaymentRepository"
Cohesion: 0.07
Nodes (14): PaymentReconciliationService, PaymentService, InterbankProvider, PaymentOutcomeResponse, ProviderSubmissionResponse, PaymentRepository, IdempotencyRecord, SubmissionDispatch (+6 more)

### Community 435 - "frontend_step_7"
Cohesion: 0.40
Nodes (5): command, failed, passed, skipped, frontend_step_7

### Community 438 - "Alert Response Runbook"
Cohesion: 0.33
Nodes (6): Alert Response Runbook, First response, Owner inputs required, Resolution and handoff, Response and recovery, Triage

### Community 439 - "Service Recovery Runbook"
Cohesion: 0.33
Nodes (6): Diagnose, Environment-specific details to approve, Recover, Safety checks, Service Recovery Runbook, Verify and hand off

### Community 440 - "notification_service_step_7"
Cohesion: 0.40
Nodes (5): command, failed, passed, skipped, notification_service_step_7

### Community 441 - "T003"
Cohesion: 0.50
Nodes (4): T003, change_type, description, file

### Community 442 - "T004"
Cohesion: 0.50
Nodes (4): T004, change_type, description, file

### Community 443 - "T005"
Cohesion: 0.50
Nodes (4): T005, change_type, description, file

### Community 444 - "T006"
Cohesion: 0.50
Nodes (4): T006, change_type, description, file

### Community 445 - "T007"
Cohesion: 0.50
Nodes (4): T007, change_type, description, file

### Community 446 - "T008"
Cohesion: 0.50
Nodes (4): T008, change_type, description, file

### Community 447 - "T009"
Cohesion: 0.50
Nodes (4): T009, change_type, description, file

### Community 448 - "T010"
Cohesion: 0.50
Nodes (4): T010, change_type, description, file

### Community 449 - "T011"
Cohesion: 0.50
Nodes (4): T011, change_type, description, file

### Community 450 - "T012"
Cohesion: 0.50
Nodes (4): T012, change_type, description, file

### Community 451 - "T013"
Cohesion: 0.50
Nodes (4): T013, change_type, description, file

### Community 452 - "T014"
Cohesion: 0.50
Nodes (4): T014, change_type, description, file

### Community 453 - "T015"
Cohesion: 0.50
Nodes (4): T015, change_type, description, file

### Community 454 - "T016"
Cohesion: 0.50
Nodes (4): T016, change_type, description, file

### Community 455 - "T018"
Cohesion: 0.50
Nodes (4): T018, change_type, description, file

### Community 456 - "T019"
Cohesion: 0.50
Nodes (4): T019, change_type, description, file

### Community 457 - "T021"
Cohesion: 0.50
Nodes (4): T021, change_type, description, file

### Community 458 - "transfer_service_step_7"
Cohesion: 0.40
Nodes (5): transfer_service_step_7, command, failed, passed, skipped

### Community 459 - "flyway"
Cohesion: 0.33
Nodes (6): default-schema, enabled, password, schemas, user, flyway

### Community 460 - "outbox"
Cohesion: 0.33
Nodes (6): outbox, topic, enabled, poll-delay-ms, send-timeout-ms, events

### Community 462 - "flyway"
Cohesion: 0.33
Nodes (6): default-schema, enabled, password, schemas, user, flyway

### Community 463 - "Local Retail seed"
Cohesion: 0.33
Nodes (6): Approve and apply the role request, Build the CLI, Complete the seed, Local Retail seed, Prepare the seed, Start prerequisites

### Community 465 - "Backup and Restore Rehearsal"
Cohesion: 0.40
Nodes (5): Backup and Restore Rehearsal, Before the rehearsal, Complete and clean up, Rehearse restore, Service-specific cautions

### Community 466 - "notification-api-core.d.mts"
Cohesion: 0.40
Nodes (4): NotificationApiError, NotificationInboxItem, NotificationListResult, NotificationReadResult

### Community 467 - "Phase 7"
Cohesion: 0.33
Nodes (6): Acceptance, Current evidence, Dependencies, Objective, Phase 7, Scope

### Community 471 - "security"
Cohesion: 0.40
Nodes (5): security, allow-http, audience, issuer-uri, jwk-set-uri

### Community 473 - "corporate"
Cohesion: 0.40
Nodes (5): base-url, client-id, client-secret, token-uri, corporate

### Community 474 - "RetailTransferServiceTests"
Cohesion: 0.23
Nodes (3): AccountEligibilityClient, AccountEligibilityResponse, RetailTransferServiceTests

### Community 475 - "Disaster Recovery and Dependency-Failure Smoke Test Plan"
Cohesion: 0.50
Nodes (4): Disaster Recovery and Dependency-Failure Smoke Test Plan, Exit criteria, Scenarios, Test controls

### Community 476 - "Independent Service Rollback Rehearsal"
Cohesion: 0.50
Nodes (4): Evidence and cleanup, Independent Service Rollback Rehearsal, Preconditions, Rehearse

### Community 477 - "Phase 8 Security, Recovery, and Rollback Evidence"
Cohesion: 0.50
Nodes (4): Additional local evidence, Phase 8 Security, Recovery, and Rollback Evidence, Recovery and rollback, Security

### Community 478 - "Party Service"
Cohesion: 0.33
Nodes (5): Build and test, Configuration, Database, Party Service, Scope

### Community 480 - "Phases 3-6"
Cohesion: 0.40
Nodes (5): Phase 3, Phase 4, Phase 5, Phase 6, Phases 3-6

### Community 490 - "NotificationService"
Cohesion: 0.21
Nodes (5): NotificationService, TransferFailedEvent, IdentityPrincipalClient, IdentityPrincipal, TransferFailedEventListener

### Community 496 - "AccountService"
Cohesion: 0.20
Nodes (4): AccountService, AccountOwnerNotEligibleException, InvalidAccountTransitionException, InvalidIdempotencyKeyException

### Community 504 - "org.junit.jupiter.api.Test"
Cohesion: 0.06
Nodes (11): IdentityPrincipalClientTests, AuditSecurityPropertiesTests, OidcIdentityPrincipalClientTests, OidcPartyReferenceClientTests, IdentityPrincipalReference, IdentityPrincipalReferenceTests, IdentitySecurityConfigurationTests, PaymentSecurityPropertiesTests (+3 more)

## Knowledge Gaps
- **75 isolated node(s):** `NOTIFICATION_INBOX_UPDATED_EVENT`, `com.banking.platform:transfer-service`, `com.banking.platform:core-banking-system`, `ACTIVE`, `INACTIVE` (+70 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 3106 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **114 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `services` connect `postgres` to `environment`, `keycloak`, `kafka-ui`?**
  _High betweenness centrality (0.013) - this node is a cross-community bridge._
- **What connects `NOTIFICATION_INBOX_UPDATED_EVENT`, `com.banking.platform:transfer-service`, `com.banking.platform:core-banking-system` to the rest of the system?**
  _75 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `01 — Identity and Account Seeding Roadmap` be split into smaller, more focused modules?**
  _Cohesion score 0.09523809523809523 - nodes in this community are weakly interconnected._
- **Why does `react` connect `package.json` to `transfer-form-client.tsx`, `app/page.tsx`, `icon.tsx`, `notification-api-core.mjs`?**
  _High betweenness centrality (0.011) - this node is a cross-community bridge._
- **Should `path` be split into smaller, more focused modules?**
  _Cohesion score 0.05445665445665446 - nodes in this community are weakly interconnected._
- **Should `IdentityMappingRepository` be split into smaller, more focused modules?**
  _Cohesion score 0.07062146892655367 - nodes in this community are weakly interconnected._
- **Should `retail-transfer-authorization/checkpoints/tasks-to-impl.yaml` be split into smaller, more focused modules?**
  _Cohesion score 0.07142857142857142 - nodes in this community are weakly interconnected._