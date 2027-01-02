# Backend Testing Strategy — Audit, TO-BE Design & T0–T5.1 Implementation Record

**Status:** Sections 1–8 are the original read-only AS-IS audit and TO-BE design (dated 2026-12-29); Section 9 records the approved, **uncommitted** implementation of T0–T3, the T4 offline slice, and T5.1 in this working tree. Section 12 records post-audit corrections to stale findings and the T4/T5.1 implementation records. **Reading rule:** quantitative AS-IS numbers and proposed pipeline sketches in §1–§8 are historical snapshots; current status is always §9 + §12.1 + §12.5 + §12.6 + §12.7. §12.8 (T5.2 plan) and §12.9 (verifier coupling review) are read-only analysis awaiting approval. No deploy/apply, software install, migration execution, secret change, commit, or push was performed.  
**Date:** 2026-12-29 (original audit); 2026-12-30 (T4 offline slice & T5.1 status sync)  
**Scope:** 14 Spring Boot services under `services/`, shared `platform-error-contract`, CLI under `tools/identity-provisioner-cli`, and the backend execution path in `.github/workflows/ci.yml`. Frontend tests are referenced only where they bound backend verification claims (currently the 4 Internet Banking BFF contracts).  
**Evidence rule:** Every AS-IS statement cites concrete files/classes/methods/workflows. Every TO-BE proposal states rationale, cost, and trade-off.  
**Relationship to prior phases:** Consistent with the approved architecture (`GitHub Actions + Docker + GHCR + Local Minikube + Cloudflare Tunnel`, Minikube retained, prebuilt JAR images, runtime `flyway.enabled=false` with pre-deploy migration Job, CI/Publish/CD separation). This document does **not** implement any prior-phase open decisions (D5–D10).

---

## 1. Executive Summary

### 1.1 Verdict

The backend already has a **non-trivial, domain-relevant test estate** — 74 Java test files with 310 `@Test`/`@ParameterizedTest` methods across 16 Maven modules — including real PostgreSQL/Testcontainers tests for authorization, idempotency, ledger postings, migrations, and outbox semantics. The problem is **not absence of tests**; it is **environment-dependent, non-hermetic test configuration plus an incomplete CI gate** that makes passing tests unreproducible in a clean runner.

### 1.2 Headline AS-IS findings (evidence-backed)

| # | Finding | Concrete evidence |
|---|---|---|
| F1 *(historical; mitigated by per-class `@DynamicPropertySource` and synthetic CI env)* | CI defined **no test environment variables**; 11 of 14 backend services rely on `${KEYCLOAK_ISSUER_URI}` / `${KEYCLOAK_JWK_SET_URI}` / `${*_TOKEN_AUDIENCE}` and `${*_DATASOURCE_*}` placeholders. Recorded failures occurred when contexts booted without overrides; current test classes override these properties, and clean-env reactor verify now passes (§1.2b). Synthetic job-scoped CI env vars are still added as defense-in-depth. | `.github/workflows/ci.yml` (pre-refactor: zero `env:` keys); `services/payment-service/src/main/resources/application.yml:30-32`; `services/payment-service/src/main/java/com/banking/platform/payment/config/PaymentSecurityProperties.java:14-35`; `services/payment-service/src/test/java/com/banking/platform/payment/persistence/PaymentRepositoryIntegrationTests.java:41-49`; `.env.example:6-8` |
| F2 *(historical; resolved in current tree)* | `@DynamicPropertySource` in `ServiceTemplateApplicationTests` (now `ServiceTemplateApplicationIntegrationTests`) sets `spring.datasource.*`, while `application.yml` reads `${SPRING_DATASOURCE_URL:}`; recorded logs show `APPLICATION FAILED TO START` on missing env vars. **Verified 2026-12-29:** with `.env` absent, this no longer reproduces — Spring Boot 3.5.16 resolves the placeholder via relaxed configuration property sources. | `services/service-template/src/main/resources/application.yml:21-26`; `services/service-template/src/main/java/com/banking/platform/servicetemplate/config/DatabaseConnectionProperties.java:8-16`; `services/service-template/src/test/java/com/banking/platform/servicetemplate/ServiceTemplateApplicationIntegrationTests.java:30-38`; `docs/task.md:35411,35416,35421,38062,38067,38465-38471` |
| F3 | 13 of 14 services depend on `org.testcontainers:postgresql` and `@Testcontainers` with `postgres:17.12`; CI (`ubuntu-latest`) has Docker, but the suite has no pinned image mirror, no retry/quarantine policy, and no resource budget for ~16 concurrent Spring contexts + PostgreSQL containers. | `services/*/pom.xml`; `services/identity-service/src/test/java/com/banking/platform/identity/web/IdentityPrincipalEndpointIntegrationTests.java:45-103`; `.github/workflows/ci.yml:220-292` |
| F4 | CI has **11 duplicated per-service jobs** that each run `platform-error-contract/pom.xml install` (11 repeats) plus a full `workspace-verify` reactor run — total test execution of the same code at least twice, with 3 backend modules (`audit-service`, `identity-provisioner`, `reporting-service`) and `tools/identity-provisioner-cli` having **no dedicated job**. | `.github/workflows/ci.yml:28-219,220-292`; `pom.xml:13-30` |
| F5 | Tests depend on **process-global state** (system properties, `System.err`, SLF4J MDC / Logback appenders) and per-class `@DynamicPropertySource` with hardcoded synthetic secrets, with **no shared `application-test.yml`**. | `services/service-template/src/test/java/com/banking/platform/servicetemplate/DatabaseConfigurationTests.java:38-83`; `tools/identity-provisioner-cli/src/test/java/com/banking/platform/identityprovisioner/cli/ProvisioningApiClientTests.java:94-120`; `services/service-template/src/test/java/com/banking/platform/servicetemplate/web/CorrelationIdFilterTests.java:31-109`; `find services -path '*/src/test/resources/*'` (only 5 SQL fixtures, zero YAML profiles) |
| F6 | No **contract tests** (Pact / Spring Cloud Contract), no **real-HTTP WireMock/MockWebServer stubs** in services (12 classes instead use in-memory `MockRestServiceServer`), no **backend E2E** against deployed services, no **JaCoCo coverage**, and no Surefire/Failsafe split; `DR_DEPENDENCY_SMOKE_TEST_PLAN.md` scenarios are `NOT RUN`, broker/outbox `BLOCKED`. | `rg -l 'MockRestServiceServer' services/*/src/test/java` → 12 files; `rg -i 'wiremock|pact|jacoco|playwright|cypress|failsafe'` across all `pom.xml` → none; `docs/operations/runbooks/DR_DEPENDENCY_SMOKE_TEST_PLAN.md:3,15-22`; `docs/reports/archive/SECURITY-HARDENING-REPORT.md:119-124`; UNVERIFIED historical reference: `docs/plans/three-frontends/BASELINE-VERIFICATION.md` is not present in the repository. |
| F7 *(historical; resolved by T1/T3)* | Recorded local/CI failures and source drift include **real product defects** as well as config drift: 401→500 on unauthenticated request, migration assertion `1 >= 3`, RFC 9457 problem type mismatch (all resolved in current tree per §1.2b), plus commented-out `requireUri` validation in Account/Ledger security properties and deprecated `@MockBean` usages. **Resolved:** `requireUri` restored in `AccountSecurityProperties.java` and `LedgerSecurityProperties.java` with 4 + 5 regression tests; zero `@MockBean` occurrences remain (`@MockitoBean` in T1). | `docs/task.md:31910-31942,35989-36040,37557-37575`; `services/account-service/src/main/java/.../AccountSecurityProperties.java`, `services/ledger-service/src/main/java/.../LedgerSecurityProperties.java`; `docs.spring.io/spring-boot/3.5/api/.../MockBean.html` |

### 1.2b Empirical verification (2026-12-29) — correction to historical findings

Before implementation, the full reactor was executed with the developer `.env` temporarily removed and synthetic CI env vars set (`KEYCLOAK_ISSUER_URI`, `KEYCLOAK_JWK_SET_URI`, `KAFKA_BOOTSTRAP_SERVERS`):

```
./mvnw -o -B -ntp clean verify   # 312 tests, 0 failures, 0 errors, 0 skipped — BUILD SUCCESS
```

**Consequence:** the `KEYCLOAK_ISSUER_URI`, `SPRING_DATASOURCE_*`, 401→500, V11 migration assertion, and RFC 9457 problem-type failures recorded in `docs/task.md` are **historical** — they no longer reproduce on the current working tree. Current integration classes are hermetic via `@DynamicPropertySource` / `@TestPropertySource`, and Spring Boot 3.5.16's relaxed configuration property source resolves `${SPRING_DATASOURCE_URL:}` from `spring.datasource.url` dynamic properties. Section 3 traces therefore document the recorded failure drivers and their resolution state, not active CI breakage. T0 was accordingly reduced to **hermeticity enforcement** (no product defects required fixing).

### 1.2c Post-implementation verification (T0–T3, 2026-12-29)

After T0–T3 (Section 9), the same clean-env full reactor check (`.env` temporarily moved away and restored with `trap`, synthetic `KEYCLOAK_ISSUER_URI` / `KEYCLOAK_JWK_SET_URI` / `KAFKA_BOOTSTRAP_SERVERS` exported only in the test shell; no `SPRING_DATASOURCE_*`):

```
./mvnw -o -B -ntp clean verify   # 350 tests (Surefire 192, Failsafe 158), 0 failures, 0 errors, 0 skipped — BUILD SUCCESS
```

Source inventory is now **83 Java test files / 348 `@Test`/`@ParameterizedTest` methods** across the 16 Maven modules, including **22 `*IntegrationTest` classes**, plus **23 Node tests** in `@corebank/api-contracts` (13 of them from the new backend↔BFF schema check). Offline-only: no new dependency, plugin, or downloadable artifact was introduced. See Section 12 for corrections to stale AS-IS findings.

### 1.2d Current verification (T0–T5.1, 2026-12-30)

After T4 offline slice (§12.5) and T5.1 (§12.6), the same clean-env full reactor check (`.env` temporarily moved away and restored with `trap`; synthetic `KEYCLOAK_ISSUER_URI`, `KEYCLOAK_JWK_SET_URI`, `KAFKA_BOOTSTRAP_SERVERS` exported only in the test shell):

```
./mvnw -o -B -ntp clean verify   # 369 tests (Surefire 207, Failsafe 162), 0 failures, 0 errors, 0 skipped — BUILD SUCCESS
python3 .github/scripts/t4-test-baseline-check.py   # PASSED (369/369)
npm test --workspace @corebank/api-contracts        # 26/26 pass
```

Source inventory: **86 Java test files / 367 `@Test`/`@ParameterizedTest` methods** across 16 Maven modules (22 `*IntegrationTest` classes; parameterized cases expand to 369 JUnit executions). T5.1 contract scope is **4 Internet Banking BFF contracts** across **3 backend services** (`account-service`, `transfer-service`, `notification-service`), verified against live Springdoc `/v3/api-docs` plus 10 verifier unit tests. Admin/Teller have **no** contract descriptor yet; **Pact, Playwright, K6 are not implemented**. See §12.6 for full evidence and §12.7 for status synchronization.

### 1.3 Proposed direction (TO-BE, summary)

1. **Hermetic test configuration first:** shared `application-test.yml` + `@ServiceConnection` Testcontainers connection details + synthetic JWT/JWK fixtures; remove env-var coupling in test context startup (Phase 0–1).
2. **Explicit test-layer separation:** Surefire unit tests (`*Test`) vs Failsafe integration tests (`*IntegrationTest`) with a single reusable Maven parent/test BOM; run unit on every PR and integration in a dedicated job with a Docker-capable runner (Phase 1–2).
3. **Single CI test pipeline with matrix, not 11 copy-pasted jobs:** `unit → contract/schema → integration (Testcontainers + EmbeddedKafka) → image smoke → optional staged E2E`, with a shared `platform-error-contract` install step, Maven cache, JUnit XML artifacts, and JaCoCo trend reporting (Phase 2–3).
4. **Risk-based additions, not blanket tooling:** consumer-driven contracts for the 3 existing frontend BFF↔backend boundaries and the Kafka `TransferFailed` event; WireMock only for genuine HTTP client boundaries; focused Keycloak/OIDC alignment checks; JaCoCo as a signal with protected-module floors; Playwright E2E only after a stable local OIDC realm exists (Phase 3–5).
5. **Keep gates aligned with prior decisions:** tests verify code, not live infrastructure provisioning; OIDC/Keycloak/Tunnel/production-readiness verification remains a separate, explicitly approved staged gate (per `check-oidc-alignment.sh`, `DR_DEPENDENCY_SMOKE_TEST_PLAN.md`).

---

## 2. AS-IS Testing Audit

> **Historical snapshot (2026-12-29).** Counts, `@MockBean` references, `requireUri` gaps, and "no contract test" claims below were true at audit time and are superseded by §12.1, §12.5, and §12.6. Current verified totals: §1.2d.

### 2.1 Quantitative inventory (source-verified)

Counted by scanning `services/*/src/test/java/**/*.java`, `platform-error-contract/src/test/java/**/*.java`, and `tools/*/src/test/java/**/*.java`, excluding `.worktrees/`:

| Layer / style (by annotation & fixture) | Test files | `@Test`/`@ParameterizedTest` methods | Representative evidence |
|---|---:|---:|---|
| Plain JUnit 5 unit (no Spring, no Mockito annotation) | 36 | 72 | `AuditArchitectureTests`, `ReportingAuthorizationServiceTests`, `CliConfigurationTests` |
| Mockito-isolated unit (`@ExtendWith(MockitoExtension.class)` or manual `mock()`) | 22 | 98 | `AuditServiceTests`, `ReportingServiceTests`, `TransferFailedEventPublisherTests` |
| Spring Boot + Testcontainers PostgreSQL integration (`@SpringBootTest`, `@Testcontainers`) | 16 | 140 | `IdentityPrincipalEndpointIntegrationTests`, `AccountEndpointIntegrationTests`, `ServiceTemplateApplicationTests` |
| **Total** | **74** | **310** | — |

Test dependency baseline (from POM XML inspection):
- All 16 modules use `spring-boot-starter-test` (JUnit 5, AssertJ, Mockito, Spring Test).
- 13 of 14 services declare `org.testcontainers:postgresql` + `org.testcontainers:junit-jupiter` (`api-docs-service` is the only service without Testcontainers).
- `transfer-service` and `notification-service` add `spring-kafka-test` (`@EmbeddedKafka`); `notification-service` adds `spring-security-test`; `identity-provisioner` adds test-scoped `flyway-core`/`flyway-database-postgresql`.
- Spring Boot parent `3.5.16`, Java 21, `maven-surefire-plugin` configured in 11 POMs to pass `<service>.service.basedir=${project.basedir}` for filesystem-based architecture/DB-bootstrap tests.
- **12 test classes** use Spring's in-memory `MockRestServiceServer` for HTTP-client slice tests (2 in `account-service`, 3 in `transfer-service`, 2 in `corporate-service`, 3 in `identity-provisioner`, 1 each in `party-service` and `branch-service`); 2 CLI test classes use a real loopback JDK `HttpServer`. No service uses WireMock/MockWebServer.
- Only **5 test resource files** exist across the entire backend: `services/account-service/src/test/resources/init-account-roles.sql`, `services/notification-service/src/test/resources/db/notification-test-roles.sql`, `services/transfer-service/src/test/resources/db/transfer-roles.sql`, and `services/service-template/src/test/resources/db/ownership-migrations/V1__create_ownership_probe.sql` + `V2__create_reliability_probes.sql`. There is **no `application-test.yml`/`.properties`** in any module.
- **Zero** occurrences of `maven-failsafe-plugin`, `jacoco-maven-plugin`, WireMock, Pact, Spring Cloud Contract, Playwright, Cypress, Selenium, K6, Gatling, or JMeter in any `pom.xml` / `package.json`.

### 2.2 Classification by requested dimension

#### (a) Unit tests (domain, service, config, architecture guard)
- Domain/application logic with manual or `@ExtendWith(MockitoExtension.class)` mocks: e.g. `AuditServiceTests.duplicateEventIsReplaySafe`, `ReportingServiceTests.rejectsRangesOverThirtyOneDays`, `TransferFailedEventPublisherTests.reschedulesFailedPublishWithDurableBackoff`.
- Architecture / hexagonal boundary guards scanning `src/main/java`: `AuditArchitectureTests.applicationLayerDoesNotDependOnJdbcOrPersistence`, `ReportingArchitectureTests`, `IdentityArchitectureTests` — rely on `*.service.basedir` surefire system property.
- Startup/config validation units: `AuditSecurityPropertiesTests.requiresIssuerAndJwkSet`, `DatabaseConfigurationTests.missingRequiredDatabaseEnvironmentVariableFailsFast` (parameterized over `SPRING_DATASOURCE_URL/USERNAME/PASSWORD`), `CliConfigurationTests`.
- Servlet filter units: `CorrelationIdFilterTests` (`MockHttpServletRequest/Response`, Logback `ListAppender`, MDC assertions).
- **Evidence of gap:** `services/api-docs-service/src/test/java/com/banking/platform/apidocs/web/OpenApiProxyControllerTests.java:25-35` (`validDocumentShapeCanBeReturned`) parses a JSON string with Jackson without invoking the controller; no success/upstream-error proxy path is tested.

#### (b) Integration tests (Spring Boot context + HTTP endpoint + cross-layer)
- 16 `@SpringBootTest` classes bootstrap the full application context with random web ports and `TestRestTemplate`/`@AutoConfigureMockMvc`.
- Coverage centers on authorization and financial invariants: `AccountEndpointIntegrationTests.customerCannotReadAnotherPartysBalanceAndLedgerIsNotCalled`, `LedgerEndpointIntegrationTests` (anonymous denial, wrong-role denial, authorized post/reversal/read/balance — cited in `docs/reports/archive/SECURITY-HARDENING-REPORT.md:105`), `PartyEndpointIntegrationTests`, `BranchEndpointIntegrationTests.codeIsUniqueWithoutCaseSensitivityAndScopedReadHidesOtherBranches`, `ProvisioningEndpointIntegrationTests.assignsAccountAndBranchScopedGrantsOnlyAfterApproval`, and `IdentityPrincipalEndpointIntegrationTests.userDirectoryRequiresReaderRoleAndReturnsOnlyExplicitlyAllowedParties` (UNVERIFIED historical baseline path: `docs/plans/three-frontends/BASELINE-VERIFICATION.md`).
- Cross-service HTTP calls in these tests are mostly **mocked at the bean level** (`@MockBean JwtDecoder`, `@MockBean IdentityPrincipalClient`, `@MockitoBean JwtDecoder`), not over a real HTTP boundary or real Keycloak.

#### (c) Repository / Database tests
- Spring Boot + Testcontainers PostgreSQL (`postgres:17.12`) with service-owned schemas, migrator/app role separation, and Flyway:
  - `AuditRepositoryIntegrationTests.insertIsDeduplicatedByEventId`
  - `PaymentRepositoryIntegrationTests`, `TransferRepositoryIntegrationTests`, `NotificationRepositoryIntegrationTests.transferFailureEventCreatesOneRecipientScopedInboxItemAndReadIsScoped`
  - `LedgerEndpointIntegrationTests` (`concurrentReplayPostsOneJournalAndOneSetOfEntries`, `insufficientFundsRejectsRetailDebitWithoutCreatingJournal`, `attemptToPostAnUnbalancedJournalIsRejectedByTheDatabase`) — real DB constraints, deferred checks, and concurrency under latches/executors.
  - `OrganizationEndpointIntegrationTests` (corporate) provisions roles via `execInContainer("psql")` and runs Flyway programmatically; asserts `runtimeRoleCannotReadMigrationHistoryOrOtherSchemas` and `runtimeRoleCannotMutateImmutablePolicyVersionOrLevels`.
  - `ServiceTemplateApplicationTests.exposesHealthAndProbeEndpoints` + `DatabaseOwnershipIntegrationTests` (`runtimeRoleCanUseOnlyExplicitlyGrantedObjectsInItsSchema`, `migrationRoleCannotCreateCrossSchemaForeignKeys`, `outboxAndDomainChangeCommitOrRollbackTogether`, `processedEventMarkerPreventsDuplicateConsumerSideEffect`) — the strongest infrastructure-contract tests in the repo.
- `IdentityPrincipalEndpointIntegrationTests.provisionDatabase` and `identity-provisioner` integration classes run `Flyway.configure()...migrate()` programmatically against a Testcontainers PostgreSQL instance; tests `scopedAuthorizationMigrationActivatesOnlyEnforcedPermissionsWithoutAssignments`, `everySeededRoleHasAVersionAndEveryVersionPermissionExists`, and `provisioningStateIsImmutableIdempotentAndSeparateFromRuntimeRole`.
- **Evidence of gap:** `reporting-service` declares Testcontainers dependencies (`services/reporting-service/pom.xml:32-33`) but has **no** `*IntegrationTest` / DB test class; its repository SQL, projections, and Flyway migrations have no automated runtime verification. Account and payment DB tests use container superuser credentials, so runtime least-privilege role regressions are not asserted there (unlike transfer, corporate, ledger-adjacent, and template tests).

#### (d) Kafka tests
- `services/notification-service/src/test/java/com/banking/platform/notification/integration/TransferFailedKafkaIntegrationTests.java:26-58` combines `@Testcontainers` (PostgreSQL), `@EmbeddedKafka(partitions = 1, topics = "banking.transfer.events.v1", bootstrapServersProperty = "spring.kafka.bootstrap-servers")`, and `@SpringBootTest`, verifying the `TransferFailed` → DLT/inbox flow with Awaitility.
- `services/transfer-service/src/test/java/com/banking/platform/transfer/application/TransferFailedEventPublisherTests.java:32-66` unit-tests the outbox publisher with a mocked `KafkaTemplate`, including `new KafkaException("broker unavailable")` → durable backoff via `outbox.markFailed`.
- Other tests explicitly **disable** Kafka/outbox: `NotificationRepositoryIntegrationTests.java:52-54` (`notification.outbox.enabled=false`, `notification.kafka.enabled=false`, `spring.kafka.bootstrap-servers=localhost:9092`); `TransferRepositoryIntegrationTests.java:71-72` (`transfer.events.outbox.enabled=false`, `localhost:9092`).
- **Evidence of gap:** `docs/reports/archive/SOURCE_CODE_ANALYSIS-2026-12-23.md:44,239` records only one real Kafka topic (`banking.transfer.events.v1`) and no production outbox publisher in some services; `docs/operations/runbooks/DR_DEPENDENCY_SMOKE_TEST_PLAN.md:22` marks broker/outbox failure injection `BLOCKED`.

#### (e) HTTP Client tests
- **12 service-side HTTP client slice classes** use `MockRestServiceServer` bound to `RestClient.Builder`/`RestTemplate` with mocked `OAuth2AuthorizedClientManager` and no network:
  - `account-service`: `HttpLedgerBalanceClientTests` (`readsAndValidatesTheLedgerBalanceContract`, `mapsLedgerServerFailuresToAnExplicitUnavailableError`, `doesNotCallLedgerWithoutAServiceAccessToken`), `IdentityPrincipalClientTests` (`forwardsTheValidatedAccessTokenAndReadsIdentityPrincipal`, `rejectsIdentityServiceForbiddenResponse`).
  - `transfer-service`: `CorporateApprovalClientTests`, `HttpLedgerExecutionClientTests` (`treatsLedgerAuthorizationFailureAsAServiceIdentityRejection`, `doesNotCallLedgerWithoutAServiceAccessToken`), `IdentityPrincipalClientTests`.
  - `corporate-service`: `OidcIdentityPrincipalClientTests.resolvesCanonicalPrincipalWithIdentityServiceClientCredentials`, `OidcPartyReferenceClientTests.obtainsClientCredentialsTokenAndSendsItOnlyToPartyService`.
  - `identity-provisioner`: `OidcAccountSeedClientTests`, `OidcKeycloakAdminClientTests` (`createsDisabledSeedWithTemporaryPasswordAndDoesNotResetOnReplay`), `OidcPartySeedClientTests`.
  - `party-service` and `branch-service`: `IdentityPrincipalClientTests.forwardsCallerTokenAndReturnsCurrentIdentityGrants` / `forwardsCallerTokenToIdentityPrincipalEndpoint` and `inactiveIdentityMappingIsDenied`.
- In-process loopback JDK `HttpServer` tests without external network: `tools/identity-provisioner-cli/src/test/java/.../DeviceAuthorizationClientTests.java` and `ProvisioningApiClientTests.java` (bearer/idempotency headers, structured 422 mapping, no token echo, retail-seed prepare/secondary-account).
- **No service uses a real local HTTP server stub (WireMock / MockWebServer)**; `MockRestServiceServer` intercepts at the `ClientHttpRequestFactory` level and therefore does not exercise real socket, TLS, timeout, or HTTP redirect handling. `api-docs-service` has no HTTP-boundary test at all for upstream `/v3/api-docs` fetching or 502 mapping (`OpenApiProxyController.java` vs `OpenApiProxyControllerTests.java`).

#### (f) Security / JWT / Keycloak tests
- Every resource-server security config constructs `JwtValidators.createDefaultWithIssuer(properties.issuerUri())` and validates issuer, audience, JWK set, and non-blank subject (`IdentitySecurityConfiguration.java:88`, `LedgerSecurityConfiguration.java:62`, `AccountSecurityConfiguration.java:69`, `TransferSecurityConfiguration.java:41`, etc.).
- Tests supply synthetic `Jwt` objects via `@MockBean`/`@MockitoBean JwtDecoder` (`IdentityPrincipalEndpointIntegrationTests.configureMockTokens`, `LedgerEndpointIntegrationTests.configureServiceTokens`, `PaymentRepositoryIntegrationTests.java:38-39`, `TransferRepositoryIntegrationTests.java:56-59`), or direct `Jwt` construction (`ReportingAuthorizationServiceTests`, `BranchAuthorizationServiceTests`, `AccountAuthorizationServiceTests`).
- Dedicated config units check issuer/audience rejection: `IdentitySecurityConfigurationTests.jwtDecoderValidatesRsaSignature` + `rejectsWrongIssuerAudienceMissingSubjectAndExpiredTokens`, `LedgerSecurityConfigurationTests.rejectsTokenWithWrongIssuerOrAudience`, `TransferSecurityPropertiesTests.requiresIssuerJwkSetAndAudience`, `PaymentSecurityPropertiesTests.requiresIssuerJwkSetAndAudience`, `AuditSecurityPropertiesTests.requiresIssuerAndJwkSet`.
- **Security-validation drift:** `AccountSecurityProperties.requireUri` and `LedgerSecurityProperties.requireUri` have URI validation commented out in main code while their integration tests still pass synthetic properties; no test asserts rejection of invalid/malformed issuer or JWK URIs for those two services, unlike `IdentitySecurityConfigurationTests.acceptsHttpOnlyWhenExplicitlyAllowedAndRejectsInvalidOrCredentialedUris`.
- **Not covered:** live Keycloak realm, client-credentials token exchange, JWK rotation, audience mapper wiring, HTTP/HTTPS issuer enforcement in a deployed environment (`docs/reports/archive/SECURITY-HARDENING-REPORT.md:119-124`), and `reporting-service`'s dead `ReportingSecurityConfiguration` (no `JwtDecoder` bean — `docs/reports/archive/SOURCE_CODE_ANALYSIS-2026-12-23.md:256,419`; `SECURITY-HARDENING-REPORT.md:24562` in `docs/task.md`).
- `deploy/local/check-oidc-alignment.sh` currently reports 5 AS-IS OIDC GAPs (issuer mismatch, missing admin/teller realm clients, localhost HTTP redirectUris, `LOCAL_DEV_ALLOW_HTTP=true`).

#### (g) Contract tests
- **No consumer-driven contract framework** (Pact / Spring Cloud Contract) exists.
- The closest artifacts are shared-format assertions in `platform-error-contract/src/test/java/.../BankingProblemContractTests.java` (`problemContainsRfc9457MembersAndLocalExtensions`, `fallbackAdviceReturnsProblemJsonAndNeverEchoesRawMessages`, `correlationFilterGeneratesIdAndRejectsInvalidHeader`) and `SecurityProblemContractTests.java` (`authenticationEntryPointReturnsProblemJsonWithWwwAuthenticateAndCorrelation`, `accessDeniedHandlerReturnsProblemJsonWithForbiddenCode`).
- Frontend runtime parsers in `frontend/packages/api-contracts/src/index.mjs` have no automated cross-language contract verification against backend OpenAPI (UNVERIFIED historical baseline path: `docs/plans/three-frontends/BASELINE-VERIFICATION.md`). **Current (T5.1, §12.6):** 4 Internet Banking BFF contracts are verified against live `/v3/api-docs` of 3 backend services via `OpenApiContractVerifier` and `bff-api-contracts.json`; Admin/Teller descriptors and Pact remain absent.

#### (h) End-to-end / smoke / operational resilience tests
- CI smoke is a **single-container** check: `.github/scripts/workspace-smoke.sh:1-58` runs `core-banking/api-docs-service:ci` on port 18090 and verifies `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness`, and `jvm.memory.used`. It exercises **no** business endpoint, **no** cross-service flow, and **no** authenticated call.
- UNVERIFIED historical reference: `docs/plans/three-frontends/BASELINE-VERIFICATION.md` was cited for frontend test scope, but is not present in the repository.
- `docs/reports/archive/SECURITY-HARDENING-REPORT.md:119-124` lists no live Client Credentials request, no end-to-end Account→Ledger or Transfer→Ledger call, no runtime ingress/network policy/reachability test, and no live multi-service E2E.
- `docs/operations/runbooks/DR_DEPENDENCY_SMOKE_TEST_PLAN.md:15-22` marks all 5 dependency-failure scenarios `NOT RUN` and broker/outbox `BLOCKED`.

### 2.3 Test configuration & environment coupling

| Mechanism | AS-IS usage | Risk |
|---|---|---|
| Per-class `@DynamicPropertySource` (15 files) | Each integration class registers its own container JDBC URL, synthetic issuer/JWK/audience, client secrets, and local HTTP toggles (e.g. `IdentityPrincipalEndpointIntegrationTests.java:92-103`, `AccountEndpointIntegrationTests.java:61-78`, `TransferFailedKafkaIntegrationTests.java:46-58`). | Duplication, drift, and hidden reliance on developer `.env` for classes that do **not** override strict placeholders. |
| `application-local.yml` | `transfer-service`, `payment-service`, `notification-service`, etc. allow HTTP and default `KAFKA_BOOTSTRAP_SERVERS:localhost:9092`; used via `@ActiveProfiles("local")` in `TransferRepositoryIntegrationTests.java:47`, `PaymentRepositoryIntegrationTests.java:30`. | "Local" profile embeds dev-trust relaxations (`allow-http: true`), inappropriate for any CI/E2E profile shared with deployed manifests. |
| `spring.config.import: optional:file:./.env[.properties]` | Present in each service `application.yml`; `.env.example` provides `KEYCLOAK_ISSUER_URI=http://localhost:8180/realms/core-banking` and per-service datasource vars; `deploy/local/setup-minikube-local.sh:6-9` generates `deploy/local/.env`. | Local developer runs pick up `.env` silently; clean CI runner has none → environment-dependent failures. |
| Surefire `<systemPropertyVariables>` | 11 service POMs pass `<svc>.service.basedir=${project.basedir}`. | Architecture guards and DB bootstrap paths fail if property or directory layout changes. |
| Global mutable state in tests | `System.setProperty/clearProperty` (`DatabaseConfigurationTests.java:38-83`), `System.err` swap (`ProvisioningApiClientTests.java:94-120`), MDC & Logback appender (`CorrelationIdFilterTests.java:31-109`). | Flaky under parallel JUnit workers or `-DforkCount=0`; must remain serial or be isolated. |

---

## 3. CI Failure Analysis

All four named failure drivers trace to the **same root cause family**: production `application.yml` declares required environment variables, the pre-refactor `ci.yml` supplied none, and test classes only partially override them. Developer machines masked this via `.env` (`deploy/local/setup-minikube-local.sh:6-9`, `.env.example`). **Status:** these traces explain the recorded failures in `docs/task.md`; empirical verification on 2026-12-29 (§1.2b) shows the current working tree no longer reproduces them, so T0–T2 focus on preventing regression (hermeticity check + synthetic CI env) and removing structural CI weaknesses rather than patching already-fixed product defects.

### 3.1 `KEYCLOAK_ISSUER_URI`

**Trace:**
1. `services/payment-service/src/main/resources/application.yml:30-32` binds `payment.security.issuer-uri: ${KEYCLOAK_ISSUER_URI}` (strict, no default). The same strict pattern appears in `corporate-service:43`, `reporting-service:26`, `audit-service:26`, `transfer-service:48`.
2. `services/payment-service/src/main/java/com/banking/platform/payment/config/PaymentSecurityProperties.java:14-35` calls `requireUri(issuerUri, "KEYCLOAK_ISSUER_URI", allowHttp)` which throws `IllegalStateException("Required environment variable KEYCLOAK_ISSUER_URI is missing")` when blank, or rejects `http://` unless `allowHttp` is true (`LOCAL_DEV_ALLOW_HTTP`). Identical guards exist in `IdentitySecurityProperties.java:14-45`, `TransferSecurityProperties.java:14-36`, `AuditSecurityProperties.java:14`, `CorporateSecurityProperties.java:21`, `PartySecurityProperties.java:9`, `BranchSecurityProperties.java:9`, `AccountSecurityProperties.java:9`, `LedgerSecurityProperties.java:10`, `NotificationSecurityProperties.java:14`, `ProvisionerSecurityProperties.java:15`, `ReportingSecurityProperties.java:14`.
3. `services/payment-service/src/test/java/com/banking/platform/payment/persistence/PaymentRepositoryIntegrationTests.java:41-49` overrides only `spring.datasource.*`, `spring.flyway.*`, `payment.outbox.enabled` — **not** `payment.security.issuer-uri`. On a clean runner, `${KEYCLOAK_ISSUER_URI}` resolves to empty string → context fails at property binding.
4. `services/identity-service/src/test/java/com/banking/platform/identity/web/IdentityPrincipalEndpointIntegrationTests.java:92-103` *does* override `identity.security.issuer-uri` via `@DynamicPropertySource`, so its unit/integration tests bootstrap; but `services/identity-service/src/main/resources/application.yml:28-29` uses `${KEYCLOAK_ISSUER_URI:}` and `IdentitySecurityProperties.java:14` will still reject a blank/HTTP value in any context that does not override it (including the running container if Secret is absent).
5. Related recorded failure: `docs/task.md:35989-36010` shows `IdentityPrincipalEndpointIntegrationTests.requiresAnAuthenticatedBearerToken` expecting `401 UNAUTHORIZED` but getting `500 INTERNAL_SERVER_ERROR` — a security-chain error-mapping defect when authentication fails unexpectedly, distinct from the missing-env startup failure.

**Classification:** Configuration/startup failure (deterministic on clean CI) + security error-mapping defect (product code).

### 3.2 `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`

**Trace:**
1. `services/service-template/src/main/resources/application.yml:21-26`:
   - `service-template.database.url: ${SPRING_DATASOURCE_URL:}` (and `username`, `password`);
   - `spring.datasource.*` then references `${service-template.database.*}`;
   - `spring.config.import` optionally loads `./.env[.properties]` and `./services/service-template/.env[.properties]`.
2. `services/service-template/src/main/java/com/banking/platform/servicetemplate/config/DatabaseConnectionProperties.java:8-16` validates each property and throws `IllegalStateException("Required environment variable SPRING_DATASOURCE_URL/USERNAME/PASSWORD is missing")`.
3. `services/service-template/src/test/java/com/banking/platform/servicetemplate/ServiceTemplateApplicationTests.java:30-38` sets `service-template.database.*` **and** `spring.datasource.*` via `@DynamicPropertySource` from `POSTGRES::getJdbcUrl`, `POSTGRES::getUsername`, `POSTGRES::getPassword` — but **does not set** the literal environment-style keys `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`. Spring's placeholder resolver looks up `${SPRING_DATASOURCE_URL:}` literally; `SystemEnvironmentPropertySource`'s relaxed mapping applies to *requesting* canonical keys from env vars, not the reverse. Thus the placeholder resolves to `""` and `DatabaseConnectionProperties` fails even though a real PostgreSQL Testcontainer is running.
4. Recorded CI/local logs confirm exactly this: `docs/task.md:35411,35416,35421,38062,38067,38546-38548,38577-38579` show three `APPLICATION FAILED TO START` diagnostics (`Required environment variable SPRING_DATASOURCE_URL/USERNAME/PASSWORD is missing`) and `ServiceTemplateApplicationTests.exposesLocalPrometheusMetricsEndpoint » IllegalState Failed to load ApplicationContext` (`docs/task.md:38074,38685`). Analysis in `docs/task.md:38129,38384,38465-38471` reaches the same root cause, noting earlier local passes were caused by env vars set elsewhere in the session.
5. `DatabaseConfigurationTests.java:38-83` intentionally asserts this fail-fast behavior when the env vars are absent, so a naive "just set dummy env vars in CI" fix would require updating those assertions or using `@TestPropertySource`/test-profile scoping.

**Classification:** Test-configuration defect (placeholder/relaxed-binding mismatch) amplified by env-var coupling.

### 3.3 Kafka broker unavailable

**Trace:**
1. Strict broker config: `services/transfer-service/src/main/resources/application.yml:25-26` (`spring.kafka.bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS}`) and `services/notification-service/src/main/resources/application.yml:19-20` (same) require an env var at context startup unless overridden. `application-local.yml` defaults to `localhost:9092` (`transfer-service:12-13`, `notification-service:3-4`).
2. Tests that need a broker use `@EmbeddedKafka`: `TransferFailedKafkaIntegrationTests.java:27-39` starts an in-JVM KRaft broker (`spring-kafka-test`, Kafka 4.x KRaft per `docs.spring.io/spring-kafka/reference/testing.html`) and overrides `spring.kafka.bootstrap-servers`.
3. Tests that do **not** need a broker hardcode a dead address and disable consumers/outbox: `NotificationRepositoryIntegrationTests.java:52-54` (`notification.kafka.enabled=false`, `spring.kafka.bootstrap-servers=localhost:9092`), `TransferRepositoryIntegrationTests.java:71-72` (`transfer.events.outbox.enabled=false`, `localhost:9092`). Any config drift that re-enables Kafka/outbox in these contexts produces `org.apache.kafka.common.errors.TimeoutException`/connection-refused against `localhost:9092`.
4. The literal string `"broker unavailable"` appears in `services/transfer-service/src/test/java/com/banking/platform/transfer/application/TransferFailedEventPublisherTests.java:52` — `failed.completeExceptionally(new KafkaException("broker unavailable"))` — a **deliberate mock** used to assert `outbox.markFailed(..., "org.springframework.kafka.KafkaException: broker unavailable")` and durable backoff (`lines 62-65`). This is a passing unit test, not a CI failure log; it proves the codebase handles broker unavailability by design.
5. Historical risk note: `docs/task.md:469` records "timeout, Kafka unavailable. Có thể retry có điều kiện" (conditional retry required), and `docs/operations/runbooks/DR_DEPENDENCY_SMOKE_TEST_PLAN.md:22` marks broker/outbox failure injection `BLOCKED`.

**Classification:** Config/startup risk (strict `${KAFKA_BOOTSTRAP_SERVERS}` and disabled-by-default broker in CI), plus intentionally simulated broker-unavailable unit case; no live broker integration in CI beyond one `@EmbeddedKafka` test class.

### 3.4 Other recorded failures and CI structural defects

| Failure | Evidence | Root-cause class |
|---|---|---|
| RFC 9457 problem type mismatch (`insufficient-funds` expected vs `insufficient_funds` actual) in `BankingProblemContractTests.problemContainsRfc9457MembersAndLocalExtensions` | `docs/task.md:31910-31942,32040-32062` | Shared contract drift; dedicated `platform-error-contract` install is repeated 11× yet no fast dedicated gate. |
| `CorrelationIdFilterTests` 1 failure (17 tests, 1 failure) | `docs/task.md:35395-35454` | Global MDC/logger state sensitivity; needs serial execution / isolation. |
| `IdentityPrincipalEndpointIntegrationTests.scopedAuthorizationMigrationActivatesOnlyEnforcedPermissionsWithoutAssignments`: expected ≥3, actual 1; also fails in isolation | `docs/task.md:35989-36040,37557-37575,39240-39320` | Flyway migration/fixture expectation drift (real product/migration coupling, not env-only). |
| 11 near-identical `<svc>` jobs + `workspace-verify` full reactor | `.github/workflows/ci.yml:28-292` | Duplicated test execution, ~12 Maven cold/warm builds, 11× `platform-error-contract:install`; 3 backend modules + CLI not in per-service jobs. |
| `workspace-verify` summary only parses `services/*/target/surefire-reports/TEST-*.xml` | `.github/workflows/ci.yml:236-276` | Excludes `platform-error-contract`, `tools/identity-provisioner-cli`, and any future `failsafe-reports`; totals can under-report. |
| `deploy/local/setup-minikube-local.sh` creates `.env` locally; CI has no `env:` | `.github/workflows/ci.yml`, `deploy/local/setup-minikube-local.sh:6-9` | Environment parity gap between developer and runner. |

---

## 4. Enterprise Testing Best Practices

1. **Hermetic, self-contained tests.** A test must start from declared inputs and disposable fixtures (container or in-memory), never from a developer's `.env` or a shared mutable database. Spring Boot's `@ServiceConnection` for Testcontainers auto-configures connection details and overrides connection properties, eliminating manual `@DynamicPropertySource` JDBC wiring ([Spring Boot 3.5 Testing — Testcontainers](https://docs.spring.io/spring-boot/3.5/reference/testing/testcontainers.html)).
2. **Choose the narrowest layer that proves the behavior.** A balanced pyramid: many fast unit tests, a meaningful middle layer of service/repository/contract tests, few broad-stack E2E tests ([Martin Fowler, Practical Test Pyramid](https://martinfowler.com/articles/practical-test-pyramid.html)). For microservices with strong integration invariants, the "honeycomb"/component-test emphasis is also defensible — the key is **deliberate balance per risk**, not dogmatic ratios ([Fowler, Test Shapes](https://martinfowler.com/articles/2021-test-shapes.html)).
3. **Separate unit vs integration execution.** Maven Surefire runs unit tests in `test`; Failsafe runs integration tests in `integration-test`/`verify` so teardown executes even on failure ([Maven Failsafe FAQ](https://maven.apache.org/surefire/maven-failsafe-plugin/faq.html), [Usage](https://maven.apache.org/surefire/maven-failsafe-plugin/usage.html)). This enables fast PR feedback and independently gated slower suites.
4. **Test at the real boundary for external dependencies.** Use real PostgreSQL via Testcontainers for SQL/migrations/constraints (`postgres:17.12` pinned already), and real broker semantics via `@EmbeddedKafka` / `KafkaContainer` where ordering, DLT, or idempotency matters ([Testcontainers Java](https://java.testcontainers.org/), [Spring Kafka Testing](https://docs.spring.io/spring-kafka/reference/testing.html)). Use HTTP stubs (WireMock) for third-party HTTP clients and **mocked `JwtDecoder`** for unit/endpoint authorization; reserve real OIDC realm tests for an explicitly provisioned staging environment.
5. **Contract verification across service boundaries.** Consumer-driven contracts (Pact JVM) or OpenAPI-based schema checks prevent frontend BFF↔backend and service↔service drift without standing up the whole system ([Pact JVM Consumer](https://docs.pact.io/implementation_guides/jvm/consumer)).
6. **Treat coverage as a diagnostic signal, not a quality proof.** JaCoCo line/branch reports per module plus trend deltas; protect critical modules with modest floors only after eliminating untestable-generated-code noise ([JaCoCo Maven Plugin](https://www.jacoco.org/jacoco/trunk/doc/maven.html)).
7. **Security is testable at multiple levels:** unit tests for issuer/audience/subject/HTTP-downgrade validators (`*SecurityPropertiesTests`), mocked-JWT endpoint authorization tests for resource scopes and fail-closed behavior, secret-redaction tests in logs, and a separate staging OIDC/Keycloak alignment gate for realm/client/audience provisioning.
8. **CI discipline:** cache Maven dependencies via `actions/setup-java`, publish JUnit XML and coverage artifacts on failure (`if: always()`), avoid global mutable test state under parallel execution, and keep compile/test secrets synthetic and non-production ([GitHub Actions: Maven](https://docs.github.com/en/actions/how-tos/use-cases-and-examples/building-and-testing/building-and-testing-java-with-maven), [Dependency caching](https://docs.github.com/en/actions/concepts/workflows-and-actions/dependency-caching)).
9. **Shift-left plus staged verification:** local `./mvnw verify` must reproduce CI exactly; expensive broad-stack/DR checks run in an isolated, approved environment with synthetic data ([DR smoke plan](../../operations/runbooks/DR_DEPENDENCY_SMOKE_TEST_PLAN.md)).
10. **Fix flaky tests at the root, never by blind retries.** Use Awaitility with bounded timeouts for async Kafka/outbox assertions, unique topic/table names per test, `@BeforeEach` cleanup (already used in `AuditRepositoryIntegrationTests.java:45-48`), and serial execution only for tests that touch global state.

---

## 5. Tool Comparison

| Concern | Candidates | Relevance to this repo | Recommendation & rationale | Cost | Trade-off |
|---|---|---|---|---|---|
| Test framework & assertions | JUnit 5 + AssertJ + Mockito (already present) | 74 files / 310 methods; `spring-boot-starter-test` 3.5.16; `spring-security-test` only in notification | Keep. Migrate deprecated `@MockBean` → `@MockitoBean` (deprecated since Boot 3.4, removal in 4.0) | Low (mechanical) | `@MockitoBean(enforceOverride=true)` fails when a bean is absent, exposing stale test doubles |
| Spring context slices | `@SpringBootTest` (15 files), `@WebMvcTest` (0), `@DataJpaTest` (0), `@AutoConfigureMockMvc` (1) | Full-context tests dominate; every new context adds startup cost | Add `@WebMvcTest` for controller serialization/error mapping and `@ServiceConnection` for DB contexts | Medium (refactor) | Slices can miss wiring bugs caught by full context; keep a small number of full-context smoke tests |
| PostgreSQL integration | Testcontainers `postgresql` (13 services) vs GH Actions `services: postgres` vs H2 | Repo uses schema-per-service, migrator/app roles, Flyway, `psql` bootstrap; H2 cannot validate PostgreSQL semantics | **Testcontainers** for all DB tests; GH Actions `services: postgres` only for optional shared E2E | Already paid; CI needs Docker | Docker-in-CI runtime overhead (~5–15 s/container) and image-pull dependency; pin `postgres:17.12` and pre-pull |
| Kafka integration | `@EmbeddedKafka` (2 POMs, 1 test class) vs `Testcontainers KafkaContainer` vs GH Actions Kafka service | Kafka 4.x KRaft embedded broker already works in `TransferFailedKafkaIntegrationTests` | Keep `@EmbeddedKafka` for Spring Kafka consumer/producer tests; add `KafkaContainer` only if broker-version parity with `apache/kafka:3.9.0` becomes required | Low (already present) | Embedded broker is in-JVM (fast) but not byte-identical to containerized `apache/kafka:3.9.0` |
| HTTP boundary stubs | WireMock vs `okhttp3.mockwebserver` vs `MockRestServiceServer` (12 classes) vs JDK `HttpServer` (CLI tests) | `MockRestServiceServer` already covers request/response mapping in 12 client-slice classes; CLI uses loopback `HttpServer`; no real-HTTP stub exists in services | Keep `MockRestServiceServer` for pure request/response mapping; adopt **WireMock** (`wiremock-spring-boot`) selectively for real socket/TLS/timeout/redirect behavior of HTTP clients and API-docs upstream | Low–Medium (new test dep) | Another dependency and stub maintenance; do not replace the 12 working slices wholesale, and do not stub internal services in business-flow tests where real contracts matter |
| Consumer-driven contracts | Pact JVM vs Spring Cloud Contract vs OpenAPI schema validation | 3 frontend BFFs (`frontend/packages/api-contracts`) + 14 REST services; **OpenAPI/file-based checks now implemented in T5.1**, no Pact framework | **OpenAPI/schema validation is DONE** (T5.1: 4 Internet Banking contracts / 3 backend services); Pact JVM for BFF↔backend and `TransferFailed` interactions remains deferred (no broker) | Low (paid); Medium (deferred) | Pact adds broker/publish workflow and versioning overhead; OpenAPI validation catches shape but not interaction semantics |
| Security / OIDC | Mocked `JwtDecoder` + Keycloak Testcontainer vs live local realm (`deploy/local/docker-compose.yml`) | 14 services validate issuer/JWK/audience; OIDC alignment currently has 5 AS-IS GAPs | Mocked `JwtDecoder` for CI authorization tests; **no** Keycloak Testcontainer in unit/integration CI; separate staging realm check | Low | Does not prove realm/client/audience provisioning; explicitly compensated by `check-oidc-alignment.sh` + DR smoke gate |
| Coverage | JaCoCo (absent) vs Cobertura | No coverage measurement at all | **JaCoCo** in Maven parent with `prepare-agent` + `report`; publish XML/HTML artifact; start with reporting only, then floors on high-risk modules | Low | Agent adds ~5–10% runtime; % coverage can be gamed — pair with mutation-minded case reviews on Ledger/Transfer/Identity |
| Browser / broad E2E | Playwright vs Cypress vs focused HTTP E2E | Frontend has `node --test` only; backend has single-container smoke | Defer browser E2E until staging realm exists; start with **API-level broad E2E** (idempotent internal transfer + notification) on isolated environment | Medium → High | Browser E2E is brittle and slow; real value only after OIDC/frontend blockers (`BASELINE-VERIFICATION.md:62`) are fixed |
| Load / resilience | K6 / Gatling vs planned DR smoke scenarios | DR plan all `NOT RUN`, broker/outbox `BLOCKED` | Keep `DR_DEPENDENCY_SMOKE_TEST_PLAN.md` as the gate; add K6 only when performance targets are defined | High | Requires approved environment, targets and stop conditions; no value before functional baseline is stable |

Official documentation for all cited tools is in [Section 11](#11-references).

---

## 6. Proposed TO-BE Testing Architecture

### 6.1 Layered model and gates

```
L0  Static/secret gates        gitleaks, compile, formatting/checkstyle (optional)      PR, every push
L1  Unit tests (Surefire)      domain, config validators, architecture guards, filter   PR, every push
L2  Contract/schema checks     platform-error-contract RFC 9457, OpenAPI schema (T5.1 DONE); Pact deferred, T5.2 file-based interaction fixtures planned   PR (fast)
L3  Component integration      @SpringBootTest + @ServiceConnection PostgreSQL,        PR (dedicated job)
                               @EmbeddedKafka for TransferFailed, @MockitoBean JwtDecoder
L4  Image & startup smoke      built JAR → Docker image → /actuator/health + readiness  PR (workspace verify)
L5  Broad-stack / staging E2E  isolated env, synthetic identities, real OIDC realm,     main / manual approval
                               idempotent retail transfer → ledger → outbox → inbox
L6  DR / resilience / load     fault injection per DR_DEPENDENCY_SMOKE_TEST_PLAN.md     scheduled / approval
```

### 6.2 Design decisions (each with rationale, cost, trade-off)

| Decision | Rationale | Cost | Trade-off / mitigation |
|---|---|---|---|
| **Shared `spring-boot-starter-test` + Testcontainers test BOM in a parent POM** (`platform-test-bom` or `test-support` module) | Eliminates version drift across 18 modules; one place for Surefire/Failsafe and JaCoCo config. | 1 new parent/BOM POM; 18 POM cleanups. | Reduces module-level freedom; modules needing special basedir properties override locally. |
| **Shared `application-test.yml` + `@ServiceConnection`** for all `@SpringBootTest` classes | Directly eliminates F1/F2 (`KEYCLOAK_ISSUER_URI`, `SPRING_DATASOURCE_*`) by supplying deterministic synthetic issuer `https://issuer.test/realms/banking`, JWK set `https://issuer.test/realms/banking/protocol/openid-connect/certs`, audiences, and DB wiring from containers. | Replace 15 `@DynamicPropertySource` blocks; keep only truly per-test overrides. | Test profile must never be packaged into runtime images (verify with Docker image scan); `__SPRING_DATASOURCE_URL` env vars in CI must be scoped to the test job only. |
| **Surefire `*Test` vs Failsafe `*IntegrationTest` split** | Fast PR signal (<minutes) with slow DB/Kafka tests in a separate, explicitly gated job; Failsafe guarantees container teardown on failure. | Rename ~16 integration classes or configure includes/excludes; 2 Maven invocations per service. | Slightly longer total pipeline; mitigated by Maven cache and parallel job matrix. |
| **Mock `JwtDecoder` with synthetic `Jwt` in L3** | Current tests already do this and cover fine-grained scopes (`SECURITY-HARDENING-REPORT.md:105-114`); avoids coupling CI to Keycloak availability. | Minimal (consolidate shared `TestJwtFactory` in test-support). | Cannot catch issuer/JWK/realm provisioning bugs; mitigated by L5 staging OIDC alignment (`check-oidc-alignment.sh`). |
| **`@EmbeddedKafka` for L3 Kafka, `KafkaContainer` only if version parity needed** | Existing `TransferFailedKafkaIntegrationTests` works with `spring-kafka-test`; matches Spring Kafka guidance. | Low. | Embedded KRaft differs from `apache/kafka:3.9.0` wire/config behavior; L5 smoke covers real broker. |
| **WireMock only at genuine HTTP client boundaries** | 12 existing `MockRestServiceServer` slices cover request/response mapping but not real socket/TLS/timeout behavior; Account/Transfer/Branch/Corporate/Party/Provisioner clients need 401/403/503 fail-closed and timeout tests; CLI already has loopback `HttpServer`. | New test dependency in ~5 POMs; ~10–15 focused stub tests. | Stubs can drift from real providers; mitigate with OpenAPI/Pact at L2, keep existing `MockRestServiceServer` slices, and add WireMock only where real HTTP semantics matter. |
| **Pact JVM + OpenAPI validation for L2 contracts** | Three frontends (`internet-banking`, `admin-portal`, `teller-portal`) and `frontend/packages/api-contracts` parse backend responses; `BankingProblemContractTests` already caught type drift (`docs/task.md:31910`). | **OpenAPI check: DONE (T5.1)**; Pact: Medium (broker or file-based pact exchange), deferred. | Consumer-driven contracts require versioning discipline; T5.1 uses file-based OpenAPI descriptors for 4 Internet Banking contracts; Admin/Teller descriptors + file-based interaction fixtures (T5.2) precede any broker decision. |
| **JaCoCo reporting with risk-based floors** | No coverage visibility today; highlights untested `reporting-service`, `api-docs-service`, payment/notification paths. | `jacoco-maven-plugin` in parent + artifact upload. | Coverage percentage is a weak proxy; start with **reporting only**, then introduce floors (e.g. 60–70% line on Ledger/Transfer/Identity) after Phase 2 stabilization. |
| **Hermetic runner with Docker + Maven cache** | 13 services require Testcontainers; GitHub-hosted `ubuntu-latest` includes Docker; `actions/setup-java` caches `.m2`. | CI minutes for ~16 PostgreSQL containers per run; use service-level matrix to bound concurrency. | Image pull flake; pin `postgres:17.12`, pre-pull in job setup, no blind retries. |
| **L5/L6 outside `ci.yml`** | Prior approved design separates CI / Publish / CD; live Keycloak/Kafka/Minikube verification belongs to an approved staging gate, not every PR. | Separate workflow + self-hosted runner environment. | No live runtime proof on PRs; explicit gate before release. |

### 6.3 Test data and secret hygiene

- All synthetic credentials in `application-test.yml` / `@TestJwtFactory` are **non-production fixtures** (e.g. `issuer.test`, `test-secret`), excluded from `gitleaks` by virtue of being obviously non-secret and never matching real credential patterns; no GitHub Secrets required for L1–L3.
- Any container env vars (`SPRING_DATASOURCE_URL/USERNAME/PASSWORD`, `KEYCLOAK_ISSUER_URI`, `KAFKA_BOOTSTRAP_SERVERS`) are set **in the CI test step only**, with synthetic values, never stored in Git, Docker images, or logs.
- `DatabaseConnectionProperties.toString()` redaction is already asserted by `DatabaseConfigurationTests.databaseConnectionPropertiesRedactConfiguredValues` and must remain intact.

---

## 7. Testing Matrix per Service

**Legend:** AS-IS columns classify verified test files; TO-BE columns propose target layers with rationale/cost/trade-off. Priority: **P0** = CI reproducibility / financial or security risk; **P1** = high-value coverage gap; **P2** = hardening; **P3** = deferred until staging/approved environment.

### 7.1 Core financial & identity services

| Service (CI job) | AS-IS classes & categories (evidence) | AS-IS gaps | TO-BE target layers (rationale / cost / trade-off) | Priority |
|---|---|---|---|---|
| **transfer-service** (`transfer-service`) | 10 files / 53 methods: `ApprovalEnforcedTransferServiceTests`, `ChannelAuthorizationServiceTests` (13 cases incl. `logsMissingPermissionsWithoutLoggingResourceIdentifiers`), `RetailTransferServiceTests` (ledger timeout/insufficient funds/reconcile), `TransferFailedEventPublisherTests` (`marksOutboxEventPublishedOnlyAfterBrokerAcknowledgement`, `reschedulesFailedPublishWithDurableBackoff`), 3 `MockRestServiceServer` client slices; `@Testcontainers` `TransferRepositoryIntegrationTests` (`@ActiveProfiles("local")`, `db/transfer-roles.sql`, app-role privilege checks, outbox disabled) | Strict `${KEYCLOAK_ISSUER_URI}` + `${KAFKA_BOOTSTRAP_SERVERS}`; `spring-kafka-test` dep unused — **no real Kafka/outbox publish→consume test**; `TransferController` full API and reconciliation scheduler untested | L1 authorization/idempotency/reconcile units (keep); L3 `@ServiceConnection` + `@EmbeddedKafka` outbox→topic publish with real `KafkaTemplate`; L5 idempotent retail transfer E2E. **Rationale:** highest financial risk. **Cost:** ~5–8 tests + shared test profile. **Trade-off:** enabling outbox in L3 adds broker startup (~10 s) | **P0** |
| **ledger-service** (`ledger-service`) | 4 files / 12 methods: `LedgerServiceTests` (`rejectsUnbalancedJournal`, `replayReturnsExistingJournal`, `postsBalancedJournal`), `LedgerSecurityConfigurationTests`, `LedgerArchitectureTests`; `LedgerEndpointIntegrationTests` (`concurrentReplayPostsOneJournalAndOneSetOfEntries`, `insufficientFundsRejectsRetailDebitWithoutCreatingJournal`, `attemptToPostAnUnbalancedJournalIsRejectedByTheDatabase`, `deniesUnauthenticatedAndWrongRoleCallers`) | `LedgerSecurityProperties.requireUri` validation commented out in main code; no HTTP client-credentials/controller-slice test; concurrency latches (5–10 s) may flake on CPU-starved runners | Restore `requireUri` validation + regression test; keep L1 journal units and L3 DB-constraint/concurrency tests with `@MockitoBean JwtDecoder`. **Rationale:** authoritative ledger. **Cost:** ~2 tests + 1 defect fix. **Trade-off:** no real Keycloak JWT validation in CI; bounded to staging gate | **P0** |
| **identity-service** (`identity-service`) | 6 files / 31 methods: `IdentityPrincipalEndpointIntegrationTests` (17+ methods: auth, scoped grants, role-version catalog, DB role boundaries, provisioning state immutability, user directory), `IdentitySecurityConfigurationTests` (`jwtDecoderValidatesRsaSignature`, HTTPS/allow-http rules), `IdentityPrincipalServiceTests`, `CorrelationIdFilterTests`, architecture/reference units | Recorded `requiresAnAuthenticatedBearerToken` 401→500 and V11 migration assertion `1 >= 3` failures (`docs/task.md:35989-36040`); no web-slice controller validation test | Fix product defects first; L3 shared `application-test.yml`; add migration idempotency & grant-revocation cases. **Rationale:** authorization source of truth. **Cost:** defect fixes + 3–5 tests. **Trade-off:** guarded migrations must remain deterministic across test ordering | **P0** |
| **identity-provisioner** (**no dedicated CI job**) | 9 files / 45 methods: 3 `MockRestServiceServer` client slices (`OidcKeycloakAdminClientTests`, `OidcAccountSeedClientTests`, `OidcPartySeedClientTests`), `AuthorizedClientManagerWiringTests` (`ApplicationContextRunner`), `ProvisionerRetailSeedPropertiesTests`; 3 `@Testcontainers` suites (`ProvisioningEndpointIntegrationTests`, `SelfRegistrationEndpointIntegrationTests`, `UserProvisioningEndpointIntegrationTests`) with test-scope Flyway + `psql` bootstrap + `@MockitoBean` clients | Not in per-service CI jobs (only reactor `workspace-verify`); Keycloak Admin/Party/Account clients mocked; registration OTP Kafka publisher only mocked (no OTP event contract test); reflection on private field in wiring test | Add dedicated CI job; L2 OTP event schema/contract; L3 WireMock for Keycloak Admin unhappy paths (409/401/timeout); L1 OTP state machine. **Rationale:** registration & provisioning security. **Cost:** 1 CI job + ~8 tests. **Trade-off:** WireMock doesn't prove real Keycloak schema | **P0** |
| **account-service** (`account-service`) | 6 files / 43 methods: `AccountAuthorizationServiceTests` (10 scoped-grant cases), `AccountServiceTests`, `HttpLedgerBalanceClientTests` + `IdentityPrincipalClientTests` (`MockRestServiceServer`), `AccountEndpointIntegrationTests` (17 cases: ownership, exact posted balance, ledger 503, retail-seed idempotency) | `AccountSecurityProperties.requireUri` validation commented out; no `@WebMvcTest` slice; no least-privilege DB role assertion | Restore `requireUri` validation; keep L3 ownership/balance tests; add WireMock client timeout/fail-closed tests and balance contract. **Rationale:** customer funds visibility. **Cost:** ~3 tests + 1 defect fix. **Trade-off:** stub maintenance | **P1** |
| **party-service** (`party-service`) | 3 files / 13 methods: `IdentityPrincipalClientTests` (`MockRestServiceServer`), `PartyEndpointIntegrationTests` (idempotent create, stale JWT grant revocation `revokedIdentityGrantIsNotRestoredByAStaleJwtPartyGrant`, Identity outage fail-closed, private reference) | Correlation-ID header case mismatch (`SOURCE_CODE_ANALYSIS.md:377`); `RetailSeedPartyController` path not directly evidenced in observed test methods; no Pact with frontend BFF | L2 OpenAPI/correlation contract + explicit retail-seed endpoint test; L3 keep Identity outage 503 test. **Rationale:** PII & stale-grant revocation. **Cost:** low. **Trade-off:** contract check catches shape, not UI behavior | **P1** |
| **corporate-service** (`corporate-service`) | 4 files / 23 methods: 2 OIDC `MockRestServiceServer` slices; `OrganizationEndpointIntegrationTests` (~20 cases: org-scoped approval policies, ordered levels, maker-checker, decision idempotency, `runtimeRoleCannotReadMigrationHistoryOrOtherSchemas`, `runtimeRoleCannotMutateImmutablePolicyVersionOrLevels`, `psql` role bootstrap) | Strict `${KEYCLOAK_ISSUER_URI}`; no pure unit tests for `OrganizationService`/`ApprovalPolicyService`/`ApprovalWorkflowService` (behavior only via large integration class); authorization model divergence (`SOURCE_CODE_ANALYSIS.md:434`) | Resolve authorization model; add L1 policy/workflow units to speed failure localization; keep L3 maker-checker/DB-privilege cases. **Rationale:** maker-checker integrity. **Cost:** medium (design-dependent). **Trade-off:** new units must wait for policy decision | **P1** |
| **payment-service** (`payment-service`) | 5 files / 15 methods: `PaymentServiceTests` (`timeoutOutcomeRemainsUnresolvedAndCreatesNoSettlement`, `terminalOutcomeCannotBeChanged`, `submitPersistsOutboxIntentAndReturnsPendingBeforeProviderDispatch`), `PaymentSubmissionDispatcherTests`, `PaymentSecurityPropertiesTests`; `PaymentRepositoryIntegrationTests` (`@ActiveProfiles("local")`, `@MockBean JwtDecoder`, outbox disabled) | **Does not override `payment.security.issuer-uri`** → clean CI context start fails (F1/§3.1); no `PaymentController` HTTP/security tests, no `PaymentReconciliationService` or provider-adapter tests; DB test uses container superuser | Fix test profile env first; add controller authorization slice + provider-adapter WireMock + UNRESOLVED reconcile tests. **Rationale:** external payment ambiguity. **Cost:** ~5 tests. **Trade-off:** needs bounded retries/timeouts | **P0** |
| **branch-service** (`branch-service`) | 4 files / 15 methods: `BranchAuthorizationServiceTests`, `IdentityPrincipalClientTests` (`MockRestServiceServer`), `BranchEndpointIntegrationTests` (case-insensitive code uniqueness, scoped read, `branchReadFailsClosedWhenIdentityServiceIsUnavailable`, `runtimeRoleCanReadOwnedDataButCannotAccessMigrationOrOtherSchemas`) | No explicit create-idempotency/conflict test; no validation/error-mapping slice; branch `requireUri` validation drift as in account/ledger | Keep L3; add idempotency + correlation/error-body contract and restore URI validation. **Rationale:** branch scope boundary. **Cost:** low. **Trade-off:** minimal incremental risk | **P2** |
| **notification-service** (`notification-service`) | 5 files / 12 methods: `NotificationServiceTests`, `NotificationDeliveryDispatcherTests`; `TransferFailedKafkaIntegrationTests` (`@EmbeddedKafka` + Postgres + Awaitility 10 s dedupe); `NotificationRepositoryIntegrationTests` (`@AutoConfigureMockMvc`, outbox claim/lease/expiry, inbox auth/scoping; Kafka disabled) | No tests for `UserRegistrationOtpEventListener`, OTP mail dispatch (`OtpNotificationService`/SMTP), internal `/internal/notifications` API auth, or Kafka DLT/retry/backoff; async Awaitility timing on constrained CI | Extend `@EmbeddedKafka` suite for OTP topic + poison event → DLT/replay; add WireMock/stub for SMTP/internal API auth. **Rationale:** event & delivery reliability. **Cost:** ~5 tests. **Trade-off:** async assertions require bounded Awaitility timeouts | **P1** |

### 7.2 Platform, supporting & template services

| Service / module (CI job) | AS-IS classes & categories (evidence) | AS-IS gaps | TO-BE target layers (rationale / cost / trade-off) | Priority |
|---|---|---|---|---|
| **service-template** (`service-template`) | 4 files / 15 methods: `DatabaseConnectionProperties` fail-fast units, `CorrelationIdFilterTests`, `ServiceTemplateApplicationTests` (health/probes/metrics), `DatabaseOwnershipIntegrationTests` (DB roles, outbox atomicity, processed-event idempotency) | `SPRING_DATASOURCE_*` placeholder mismatch breaks `ServiceTemplateApplicationTests` on clean CI (F2/F3.2); global `System.setProperty` and MDC/appender state | Fix property binding (align `@DynamicPropertySource` keys or test profile) and keep ownership tests as the reference contract. **Rationale:** template is copied by new services. **Cost:** 1 config change. **Trade-off:** must preserve fail-fast negative tests in `DatabaseConfigurationTests` | **P0** |
| **audit-service** (**no dedicated CI job**) | 4 files / 5 methods: `AuditArchitectureTests`, `AuditServiceTests` (replay-safe dedupe), `AuditSecurityPropertiesTests`, `AuditRepositoryIntegrationTests` (Testcontainers, dedupe/search) | No HTTP/JWT authorization tests; no pagination/redaction/retention/concurrent-insert tests; no dedicated job | Add dedicated CI job; add `@WebMvcTest` authorization + search/limit contract. **Rationale:** audit trail integrity. **Cost:** 1 job + ~4 tests. **Trade-off:** mock `JwtDecoder` limits realm proof | **P1** |
| **reporting-service** (**no dedicated CI job**) | 3 files / 7 methods: `ReportingArchitectureTests`, `ReportingAuthorizationServiceTests`, `ReportingServiceTests` — **all unit**; declares Testcontainers deps but no DB test | Zero repository/Flyway/projection runtime test; dead `ReportingSecurityConfiguration` with no `JwtDecoder` bean (`SOURCE_CODE_ANALYSIS.md:256,419`); no dedicated CI job | Fix security wiring; add `ReportingRepositoryIntegrationTests` (`@ServiceConnection`) + controller authorization slice + dedicated CI job. **Rationale:** financial reporting correctness & auth gap. **Cost:** medium (2–4 integration tests + defect fix). **Trade-off:** projection tables depend on upstream data fixtures | **P0** |
| **api-docs-service** (`api-docs-service`) | 1 file / 2 methods: `OpenApiProxyControllerTests` (unknown service 404 + tautological JSON parse) | No proxy success/502 tests, no `@WebMvcTest`/MockMvc, no upstream stub; unauthenticated endpoint | Add WireMock/MockWebServer upstream stub tests for 200/404/invalid-JSON/`RestClientException` → 502. **Rationale:** only service with CI image smoke. **Cost:** 1 test dep + 4 tests. **Trade-off:** low | **P1** |
| **platform-error-contract** (installed in 11 jobs; no own job) | 2 files / 6 methods: `BankingProblemContractTests`, `SecurityProblemContractTests` (RFC 9457 members, 401/403 problem JSON, correlation filter, no raw message echo) | Recorded problem-type drift (`insufficient-funds` vs `insufficient_funds`, `docs/task.md:31910`); no dedicated fast gate; CI summary excludes it | Dedicated `contract-verify` job + OpenAPI/error-code schema check; keep full reactor. **Rationale:** shared contract blast radius. **Cost:** 1 job. **Trade-off:** tiny | **P0** |
| **tools/identity-provisioner-cli** (reactor only) | 4 files / 13 methods: `CliConfigurationTests`, `DeviceAuthorizationClientTests`, `IdentityProvisionerCliTests`, `ProvisioningApiClientTests` (loopback JDK `HttpServer`, no token echo) | Global `System.err`/property mutation; no `slow_down`, expired-token, timeout coverage; reactor-only job | Add dedicated job or CLI matrix entry; add error-path tests; isolate global state. **Rationale:** operator tooling handles tokens. **Cost:** low. **Trade-off:** minimal | **P2** |

---

## 8. Proposed GitHub Actions Pipeline

> **Implementation note (T2 + T5.1).** The 7-job structure below is implemented in `.github/workflows/ci.yml` with `unit-test` / `integration-test` matrices and an explicit `Verify OpenAPI contract descriptor and verifier (offline)` step in `contract-check`. The proposed `LOCAL_DEV_ALLOW_HTTP` env line in §8.2 was **not** adopted; actual CI uses only the 3 synthetic vars listed in §9 T0. `ci-summary` functionality is implemented inside `workspace-verify` (baseline gate + summary).

### 8.1 Structure (replacing the 11 duplicated `verify` jobs in `.github/workflows/ci.yml`)

```yaml
# .github/workflows/ci.yml (proposed shape; implemented as 7 jobs in T2, extended in T5.1)
name: CI
on: { push: { branches: [main] }, pull_request: {} }
permissions: { contents: read }

jobs:
  secret-scan:        # unchanged (gitleaks-action@v2.3.9)
  fast-check:         # compile + Surefire unit tests + shared contract test, matrix over 18 modules
  contract-check:     # platform-error-contract verify + OpenAPI schema validation (+ Pact later)
  integration-test:   # Failsafe *IntegrationTest, matrix over 13 Testcontainers services
                      # Docker on ubuntu-latest; pin postgres:17.12; synthetic env in step scope
  workspace-verify:   # single full reactor `./mvnw -B -ntp clean verify -DskipITs` (or gated),
                      # Docker image build check, workspace-smoke.sh (api-docs health/metrics)
  frontend-verify:    # unchanged (lint/typecheck/test/build for 3 apps)
  ci-summary:         # aggregate JUnit XML (surefire + failsafe + contract + tools) and JaCoCo
```

### 8.2 Concrete test-step env (synthetic, job-scoped — no GitHub Secrets)

```yaml
env:
  KEYCLOAK_ISSUER_URI: https://issuer.test/realms/banking
  KEYCLOAK_JWK_SET_URI: https://issuer.test/realms/banking/protocol/openid-connect/certs
  KAFKA_BOOTSTRAP_SERVERS: localhost:9092
  LOCAL_DEV_ALLOW_HTTP: "true"          # PROPOSED ONLY — not adopted in ci.yml (T0 keeps 3 synthetic vars, no LOCAL_DEV_ALLOW_HTTP)
  # Service-scoped datasource & audience vars come from application-test.yml + @ServiceConnection,
  # or are set explicitly per matrix cell with synthetic values (never real credentials).
```

**Rationale:** eliminates F1/F2/F3.1 while keeping CI hermetic and secret-free. **Cost:** ~10 synthetic env entries. **Trade-off:** matches production env var *names* but not production *values*; L5 staging verifies real provisioning.

### 8.3 Matrix & gate design

| Gate | Command | Runner | Duration target (est.) | Fail-fast? | Why |
|---|---|---|---|---|---|
| `fast-check` | `./mvnw -B -ntp -f <module>/pom.xml test` via `strategy.matrix.module` (18 modules, max-parallel 4) | `ubuntu-latest` | 1–3 min/job | yes | Fastest feedback on pure logic/config units; Maven cache via `actions/setup-java@v4` |
| `contract-check` | `./mvnw -B -ntp -f platform-error-contract/pom.xml verify` + OpenAPI schema check | `ubuntu-latest` | <2 min | yes | Shared error contract is installed by every service; fail here before duplicating work |
| `integration-test` | `./mvnw -B -ntp -f services/<svc>/pom.xml verify -Dtest='!*IntegrationTest' -Dit.test='*IntegrationTest'` (or Failsafe profile) | `ubuntu-latest` (Docker + `postgres:17.12` pre-pull) | 3–8 min/job (matrix 13 services, max-parallel 3) | yes | Hermetic DB/Kafka integration; bounded concurrency avoids runner CPU/memory saturation |
| `workspace-verify` | `./mvnw -B -ntp clean verify` + Docker image build loop + `workspace-smoke.sh` | `ubuntu-latest` | 8–15 min | no (after matrix green) | Proves reactor compatibility, JAR→image build, and actuator health/readiness/metrics |
| `ci-summary` | parse `**/target/surefire-reports/TEST-*.xml` **and** `**/target/failsafe-reports/TEST-*.xml`; upload JaCoCo XML/HTML | `ubuntu-latest` (`if: always()`) | <1 min | n/a | Fixes `.github/workflows/ci.yml:236-276` report gap (contract/CLI/ITs excluded) |

### 8.4 Artifacts, caching & secret hygiene
- **Cache:** `actions/setup-java@v4` with `cache: maven`; keep `cache-dependency-path` pointing to all `pom.xml` files if using explicit cache.
- **Artifacts:** `actions/upload-artifact@v4` for Surefire/Failsafe XML and `target/site/jacoco/` on `if: always()`; no JARs/secrets.
- **Secrets:** L1–L4 require **zero GitHub Secrets**; synthetic fixtures only. Any future staging E2E uses the self-hosted runner + existing approved Secret sources, never workflow literals or Docker image layers.
- **Dependency on prior decisions:** This workflow does not touch GHCR publish (`publish.yml`), CD (`cd-deploy.yml`), Cloudflare Tunnel, or D5–D10.

**Rationale for separating CI from Publish/CD:** prior approved design; failures in unit/integration never reach image publication or cluster deployment. **Cost:** more workflow files/jobs than current single `ci.yml`. **Trade-off:** longer end-to-end CI wall time, offset by matrix parallelism and early fail-fast gates.

---

## 9. Implementation Roadmap by Phase

Aligned with the existing 7-phase CI/CD roadmap (`docs/devops/ci-cd/local-kubernetes/implementation-roadmap.md`) but scoped strictly to testing.

| Phase | Scope (TO-BE) | Exit criteria | Est. effort | Depends on |
|---|---|---|---|---|
| **T0 — Reproduce & stabilize (P0) — DONE** | Reproduced clean-env reactor (`.env` removed + synthetic env vars): **312/312 tests pass**, confirming recorded `docs/task.md` failures are already fixed. Enforced hermeticity in CI via `hermetic-check` job + synthetic job-scoped `KEYCLOAK_ISSUER_URI` / `KEYCLOAK_JWK_SET_URI` / `KAFKA_BOOTSTRAP_SERVERS` env (no `SPRING_DATASOURCE_*`, to preserve `DatabaseConfigurationTests` fail-fast assertions). | Clean-env `./mvnw -o -B -ntp clean verify` = 312 tests, 0 failures, 0 errors; `.env` restored untouched. | Done | None |
| **T1 — Config & execution hygiene (P0) — DONE** | Split Surefire (`**/*IntegrationTest*.java` excluded) / Failsafe (`**/*IntegrationTest*.java` included, same `*.service.basedir` properties) across all 13 service POMs; renamed `ServiceTemplateApplicationTests` → `ServiceTemplateApplicationIntegrationTests`; migrated 8 files from deprecated `@MockBean` → `@MockitoBean`; fixed CI summary XML globs to include all 16 modules and Failsafe reports. | Full reactor offline clean verify = 312/312 (Surefire 153, Failsafe 140, contract 6, CLI 13); per-module `test` (26 unit) and `test-compile failsafe:integration-test failsafe:verify` (17 IT) verified on `account-service`; `service-template` unit (7) + IT (10) verified. Shared `application-test.yml` / `@ServiceConnection` / global-state isolation deferred as no active CI failure requires them. | Done | T0 |
| **T2 — CI pipeline refactor (P0) — DONE** | Replaced 11 duplicated per-service jobs with `secret-scan`, `hermetic-check`, `contract-check`, `unit-test` matrix (16 modules, max-parallel 4), `integration-test` matrix (13 Testcontainers services, max-parallel 3, `docker pull postgres:17.12`), `workspace-verify` (full reactor + all-report summary + artifacts + image builds + smoke), `frontend-verify` unchanged. | `yaml.safe_load` valid; 7 jobs with correct `needs`; matrix unit (contract install + `service-template test`) and Failsafe IT commands verified clean-env; summary parser reports 16 modules / 312 tests; no secrets in workflow. | Done | T1 |
| **T3 — Risk-based coverage (P1) — DONE (offline scope)** | Restored `requireUri` in Account/Ledger with `AccountSecurityPropertiesTests` (4) + `LedgerSecurityPropertiesTests` (5); fixed nullable SQL filter binding (`CAST(? AS VARCHAR)`) in `JdbcReportingRepository` and added `ReportingRepositoryIntegrationTests` (4) + `ReportingEndpointAuthorizationIntegrationTests` (5, `@MockitoBean JwtDecoder`, RFC 9457 401/403/200); added `TransferOutboxKafkaIntegrationTests` (2, `@EmbeddedKafka` + Testcontainers, publish/ack + broker failure backoff); `PaymentReconciliationServiceTests` (3) + `PaymentControllerAuthorizationIntegrationTests` (2); `AuditEndpointAuthorizationIntegrationTests` (3); `UserRegistrationOtpKafkaIntegrationTests` (2, OTP idempotency + poison→DLT); expanded `OpenApiProxyControllerTests` (2→6, loopback JDK `HttpServer` 200/404/invalid-JSON/unreachable→502); added 4 Keycloak Admin 401/409/404/500 unhappy-path tests to `OidcKeycloakAdminClientTests`; added `frontend/packages/api-contracts/contracts/bff-api-contracts.json` + `test/backend-schema.test.mjs` (13 tests) verifying backend Java record fields against all 3 BFF parsers, wired into `frontend-verify`. | Clean-env reactor `./mvnw -o -B -ntp clean verify` = **350 tests** (Surefire 192, Failsafe 158), 0 failures/errors/skipped; `npm test --workspace @corebank/api-contracts` = 23/23; YAML/XML valid; `.env` restored. JaCoCo floors/reports, WireMock, and Pact deferred — see §12. | Done | T2 |
| **T4 — Coverage gates & staging E2E (P2) — PARTIAL (offline slice DONE; staging/DR/JaCoCo BLOCKED)** | **Offline slice (done):** hermetic JUnit-execution baseline gate (`docs/specs/testing-strategy/t4-test-baseline.json` + `.github/scripts/t4-test-baseline-check.py`, wired into `workspace-verify`), cross-service file-based `TransferFailed` event-contract check (4 tests), OIDC/JWKS-unavailable axis added to reporting integration tests (1 test), and central fail-closed RFC 9457 401 fix for bearer `AuthenticationServiceException` in `platform-error-contract` (1 unit test). **Still blocked:** JaCoCo line/branch floors, WireMock/Pact, staging E2E, DR smoke. | Baseline gate green (356 tests at T4 close, 0 failures/errors/skipped, required high-risk test classes present; floor later calibrated to **369** in T5.1, §12.6); OIDC outage returns `401 application/problem+json` instead of 500 without bypassing token validation; staging/DR gates recorded separately. | 1–2 sprints for remaining | T3 + offline cached artifacts only; **Readiness (2026-12-29):** no JaCoCo/WireMock/Pact in `~/.m2` (offline, no install); `check-oidc-alignment.sh` reports 5 gaps (issuer mismatch, missing `core-banking-admin`/`core-banking-teller`, non-HTTPS redirectUri, `LOCAL_DEV_ALLOW_HTTP=true`); DR scenarios remain `NOT RUN`/`BLOCKED` per `DR_DEPENDENCY_SMOKE_TEST_PLAN.md`. See §12.5. |
| **T5.1 — OpenAPI/Schema Contract Check (P3) — DONE** | File-based OpenAPI contract verification against `frontend/packages/api-contracts/contracts/bff-api-contracts.json` via `OpenApiContractVerifier` (`swagger-models-jakarta` 2.2.55 already cached + Jackson), 10 verifier unit tests (2 valid, 7 drift variants, 1 descriptor check), 3 live `/v3/api-docs` checks in existing integration tests, 3 Node descriptor tests, `@Schema(requiredMode = REQUIRED)` on 5 BFF DTOs to fix real `required` drift, explicit `contract-check` CI step, baseline floor raised 356 → 369. **Scope:** 4 Internet Banking BFF contracts / 3 backend services (`account-service`, `transfer-service`, `notification-service`). | Clean-env reactor `./mvnw -o -B -ntp clean verify` = **369 Java tests** (Surefire 207, Failsafe 162), 0 failures/errors/skipped; `python3 .github/scripts/t4-test-baseline-check.py` = PASSED; `npm test --workspace @corebank/api-contracts` = **26/26**; YAML valid. | Done | T3 contracts + cached `swagger-models-jakarta` only; **no** T4 blockers required |
| **T5 remainder — interaction fixtures, Pact broker, Playwright, K6 (P3) — BACKLOG / BLOCKED** | T5.2 file-based interaction fixtures (planned, §12.8); Pact broker/versioning; browser E2E (Playwright) after frontend OIDC blockers (`BASELINE-VERIFICATION.md:62`); load testing (K6) after performance targets approved. **Not implemented:** Admin/Teller contract descriptors, Pact, Playwright, K6. | Approved performance/availability targets and stable staging environment; resolved OIDC/D6–D10 and artifact-mirror policy. | Backlog | T4 blockers (§12.4) + approved targets |

---

## 10. Risks, Trade-offs & Recommendations

| Risk / trade-off | Impact | Mitigation / recommendation |
|---|---|---|
| **Environment-parity illusion (highest)** — local `.env` masks missing CI variables; tests pass on developer machines and break in clean runner (F1/F2). | Blocks PRs unpredictably; erodes trust in CI. | Introduce `application-test.yml` + synthetic job-scoped env in T0/T1; add a CI step asserting no `.env` file is present before tests. **Trade-off:** removes convenience of implicit local `.env`; developers must run `./mvnw verify` with the same test profile. |
| **Testcontainers Docker dependency** — 13 services × `postgres:17.12`; image pull/flake or runner resource exhaustion. | Flaky integration jobs; slow CI. | Pin image, pre-pull, cap matrix `max-parallel`, use `@ServiceConnection` and singleton containers per test class where safe. **Trade-off:** slower than H2, but H2 cannot validate PostgreSQL schemas/roles/Flyway — worth the cost for a core banking system. |
| **Mocked `JwtDecoder` gives false security confidence** — all authorization tests use synthetic `Jwt`, never a real Keycloak realm. | Real issuer/audience/role-mapping defects escape CI (5 current OIDC GAPs; `reporting-service` dead config). | Keep CI hermetic but add mandatory staging OIDC alignment check + DR "OIDC unavailable" scenario; fix `reporting-service` security wiring in T3. **Trade-off:** staging gate is slower and requires D6/D7/D10 decisions; do not bypass it for release. |
| **Global mutable test state** — `System.setProperty`, `System.err`, MDC, Logback appenders. | Flaky under parallel JUnit execution. | Isolate or mark `@Execution(SAME_THREAD)` / non-parallel suite; prefer injection over static mutation. **Trade-off:** serial execution costs seconds but eliminates intermittent failures. |
| **CI duplication & cost** — 11 service jobs each install shared contract + full reactor re-run. | Wasted runner minutes; divergent coverage reporting. | Matrix refactor (T2) with `contract-check` once and reactor gate once. **Trade-off:** shared matrix config is less per-service customizable; use explicit per-service overrides where needed. |
| **Coverage targets as quality gates** | Goodhart's law (tests written to hit lines, not behavior). | Report JaCoCo first; set modest floors only on critical modules after baseline; pair with mandatory review of new tests on Ledger/Transfer/Identity. **Trade-off:** floors add enforcement friction but protect high-risk paths. |
| **Pact / WireMock proliferation** | Stub maintenance burden and drift from real providers. | Adopt WireMock only for real HTTP client adapters; start Pact with file-based pacts for 3 BFF boundaries before considering a broker. **Trade-off:** deferred full contract infrastructure lowers early confidence but avoids premature complexity. |
| **No auto rollback / no live destructive tests** | Prior phase prohibits auto destructive rollback; DR plan is `NOT RUN`. | Keep L5/L6 fault injection in isolated approved environments with synthetic data and explicit stop conditions (`DR_DEPENDENCY_SMOKE_TEST_PLAN.md:5-11`). **Trade-off:** production-like resilience remains unverified until approved. |
| **Scope discipline** | Ad-hoc test refactors risk touching user's uncommitted work (especially `.worktrees/`). | Apply T0–T5 changes only after explicit approval, file by file; never revert/format unrelated untracked files. |

### Top recommendations (historical, 2026-12-29 — superseded by §9/§12)
1. ~~Approve T0 first~~ — **DONE** (hermeticity gate + synthetic CI env; no product-test defects required fixing, §1.2b).
2. ~~Approve T1/T2 together~~ — **DONE** (Surefire/Failsafe split, CI 7-job matrix; shared `application-test.yml` deferred).
3. ~~Defer T3–T5~~ — **T3 + T4 offline slice + T5.1 DONE**; T4 blocking items (JaCoCo/WireMock/Pact/OIDC/DR) and T5.2–T5.4 (interaction fixtures, Pact broker, Playwright, K6) remain gated on §12.4 blockers and D6/D7/D9/D10 decisions.

---

## 11. References

### Repository evidence
- `.github/workflows/ci.yml` — **7-job** CI pipeline (14-job count is historical AS-IS from 2026-12-29; includes `Verify OpenAPI contract descriptor and verifier (offline)` since T5.1).
- `.github/scripts/workspace-smoke.sh` — API docs health/metrics smoke test.
- `pom.xml` — 18-module Maven reactor.
- `services/*/pom.xml`, `platform-error-contract/pom.xml`, `tools/identity-provisioner-cli/pom.xml` — test dependencies and Surefire config.
- `services/service-template/src/main/resources/application.yml`, `services/service-template/src/main/java/.../DatabaseConnectionProperties.java`, `services/service-template/src/test/java/.../ServiceTemplateApplicationTests.java`, `.../DatabaseConfigurationTests.java`, `.../DatabaseOwnershipIntegrationTests.java`, `.../web/CorrelationIdFilterTests.java`.
- `services/identity-service/src/main/resources/application.yml`, `services/identity-service/src/main/java/.../IdentitySecurityProperties.java`, `services/identity-service/src/test/java/.../IdentityPrincipalEndpointIntegrationTests.java`, `.../IdentitySecurityConfigurationTests.java`.
- `services/payment-service/src/main/resources/application.yml`, `services/payment-service/src/main/java/.../PaymentSecurityProperties.java`, `services/payment-service/src/test/java/.../PaymentRepositoryIntegrationTests.java`.
- `services/transfer-service/src/main/resources/application.yml`, `.../application-local.yml`, `services/transfer-service/src/test/java/.../TransferFailedEventPublisherTests.java`, `.../TransferRepositoryIntegrationTests.java`.
- `services/account-service/src/test/java/.../AccountEndpointIntegrationTests.java`, `.../AccountAuthorizationServiceTests.java`, `.../integration/HttpLedgerBalanceClientTests.java`, `src/test/resources/init-account-roles.sql`.
- `services/ledger-service/src/test/java/.../LedgerEndpointIntegrationTests.java`, `.../LedgerSecurityConfigurationTests.java`, `services/ledger-service/src/main/java/.../LedgerSecurityProperties.java`.
- `services/transfer-service/src/test/java/.../RetailTransferServiceTests.java`, `.../ChannelAuthorizationServiceTests.java`, `.../integration/HttpLedgerExecutionClientTests.java`, `src/test/resources/db/transfer-roles.sql`.
- `services/identity-provisioner/src/test/java/.../ProvisioningEndpointIntegrationTests.java`, `.../SelfRegistrationEndpointIntegrationTests.java`, `.../UserProvisioningEndpointIntegrationTests.java`, `.../integration/OidcKeycloakAdminClientTests.java`.
- `services/party-service/src/test/java/.../PartyEndpointIntegrationTests.java`; `services/branch-service/src/test/java/.../BranchEndpointIntegrationTests.java`; `services/corporate-service/src/test/java/.../OrganizationEndpointIntegrationTests.java`.
- `services/notification-service/src/test/java/.../TransferFailedKafkaIntegrationTests.java`, `.../NotificationRepositoryIntegrationTests.java`, `src/test/resources/db/notification-test-roles.sql`.
- `services/audit-service/src/test/java/.../AuditRepositoryIntegrationTests.java`, `.../web/AuditEndpointAuthorizationIntegrationTests.java`; `services/reporting-service/src/main/java/.../persistence/JdbcReportingRepository.java`, `services/reporting-service/src/test/java/.../persistence/ReportingRepositoryIntegrationTests.java`, `.../web/ReportingEndpointAuthorizationIntegrationTests.java`; `services/api-docs-service/src/test/java/.../OpenApiProxyControllerTests.java`.
- T3 additions: `services/account-service/src/main/java/.../config/AccountSecurityProperties.java`, `services/ledger-service/src/main/java/.../config/LedgerSecurityProperties.java`, `.../config/*SecurityPropertiesTests.java`; `services/transfer-service/src/test/java/.../integration/TransferOutboxKafkaIntegrationTests.java`; `services/payment-service/src/test/java/.../application/PaymentReconciliationServiceTests.java`, `.../web/PaymentControllerAuthorizationIntegrationTests.java`; `services/notification-service/src/test/java/.../integration/UserRegistrationOtpKafkaIntegrationTests.java`; `services/identity-provisioner/src/test/java/.../integration/OidcKeycloakAdminClientTests.java`; `frontend/packages/api-contracts/contracts/bff-api-contracts.json`, `.../test/backend-schema.test.mjs`.
- T4 offline & T5.1 additions: `docs/specs/testing-strategy/t4-test-baseline.json`, `.github/scripts/t4-test-baseline-check.py`, `docs/specs/testing-strategy/contracts/transfer-failed-event.json`, `platform-error-contract/src/main/java/.../OpenApiContractVerifier.java`, `platform-error-contract/src/main/java/.../ProblemBearerTokenAuthenticationPostProcessor.java`, `platform-error-contract/src/test/java/.../OpenApiContractVerifierTests.java`, `.../ProblemBearerTokenAuthenticationPostProcessorTests.java`, `frontend/packages/api-contracts/contracts/bff-api-contracts.json` (`openapi` blocks), `frontend/packages/api-contracts/test/backend-schema.test.mjs`, and `@Schema(requiredMode = REQUIRED)` on the 5 BFF DTOs in `account-service`, `transfer-service`, `notification-service`.
- `platform-error-contract/src/test/java/.../BankingProblemContractTests.java`, `.../SecurityProblemContractTests.java`.
- `tools/identity-provisioner-cli/src/test/java/.../DeviceAuthorizationClientTests.java`, `.../ProvisioningApiClientTests.java`, `.../CliConfigurationTests.java`, `.../IdentityProvisionerCliTests.java`.
- `.env.example`, `deploy/local/setup-minikube-local.sh`, `deploy/local/docker-compose.yml`, `deploy/local/check-oidc-alignment.sh`.
- `docs/task.md` — recorded Maven failure logs and analyses (lines 31910–31942, 35395–35454, 35989–36040, 37557–37575, 38062–38074, 38465–38471, 39240–39320).
- UNVERIFIED historical reference: `docs/plans/three-frontends/BASELINE-VERIFICATION.md` — cited as test and OIDC baseline, but not present in the repository.
- `docs/reports/archive/SECURITY-HARDENING-REPORT.md` — test counts and not-run lists.
- `docs/reports/archive/SOURCE_CODE_ANALYSIS-2026-12-23.md` — Kafka/security/migration architecture notes.
- `docs/operations/runbooks/DR_DEPENDENCY_SMOKE_TEST_PLAN.md` — resilience scenario status.
- `docs/devops/ci-cd/local-kubernetes/implementation-roadmap.md` — approved CI/CD phase & decision context.

### Official external documentation
- [Spring Boot 3.5 — Testing](https://docs.spring.io/spring-boot/3.5/reference/testing/index.html)
- [Spring Boot 3.5 — Testcontainers & `@ServiceConnection`](https://docs.spring.io/spring-boot/3.5/reference/testing/testcontainers.html)
- [Spring Boot 3.5 — `@MockBean` deprecation (for removal in 4.0)](https://docs.spring.io/spring-boot/3.5/api/java/org/springframework/boot/test/mock/mockito/MockBean.html)
- [Spring Framework — `@MockitoBean` and `@MockitoSpyBean`](https://docs.spring.io/spring-framework/reference/testing/annotations/integration-spring/annotation-mockitobean.html)
- [Spring for Apache Kafka — Testing Applications (`@EmbeddedKafka`, KRaft)](https://docs.spring.io/spring-kafka/reference/testing.html)
- [Testcontainers for Java](https://java.testcontainers.org/) · [JUnit 5 integration](https://java.testcontainers.org/test_framework_integration/junit_5/)
- [JUnit 5 User Guide](https://docs.junit.org/current/user-guide/index.html)
- [Apache Maven Surefire / Failsafe — Introduction](https://maven.apache.org/surefire/maven-failsafe-plugin) · [FAQ](https://maven.apache.org/surefire/maven-failsafe-plugin/faq.html)
- [JaCoCo — Maven Plug-in](https://www.jacoco.org/jacoco/trunk/doc/maven.html)
- [WireMock — Spring Boot + JUnit 5 Integration](https://wiremock.org/3.x/docs/spring-boot/)
- [Pact JVM — Consumer](https://docs.pact.io/implementation_guides/jvm/consumer)
- [GitHub Docs — Building and testing Java with Maven](https://docs.github.com/en/actions/how-tos/use-cases-and-examples/building-and-testing/building-and-testing-java-with-maven)
- [GitHub Docs — Dependency caching](https://docs.github.com/en/actions/concepts/workflows-and-actions/dependency-caching)
- [GitHub Docs — PostgreSQL service containers](https://docs.github.com/en/actions/configuring-and-managing-workflows/creating-postgresql-service-containers)
- [Martin Fowler — The Practical Test Pyramid](https://martinfowler.com/articles/practical-test-pyramid.html) · [On the Diverse And Fantastical Shapes of Testing](https://martinfowler.com/articles/2021-test-shapes.html)

---

## 12. Post-audit corrections, T3 coverage map & deferred tooling

### 12.1 Stale AS-IS findings corrected during T3

| Original claim | Current reality (verified 2026-12-29) |
|---|---|
| §2.2(f), §7.2, §10: `reporting-service` has a **dead `ReportingSecurityConfiguration` with no `JwtDecoder` bean** (citing `SOURCE_CODE_ANALYSIS.md:256,419` and `docs/task.md:24562`). | **Stale.** `services/reporting-service/src/main/java/com/banking/platform/reporting/config/ReportingSecurityConfiguration.java` already declares a `JwtDecoder` bean built with `JwtValidators.createDefaultWithIssuer(...)` and issuer/audience/subject checks. `ReportingRepositoryIntegrationTests.reportingSecurityConfigurationWiresAJwtDecoder` asserts it resolves to `NimbusJwtDecoder`, and `ReportingEndpointAuthorizationIntegrationTests` exercises 401/403/200 through the real filter chain with `@MockitoBean JwtDecoder`. No security-wiring defect fix was needed. |
| §2.2(c), §7.2: `reporting-service` has zero DB/Flyway/projection tests; its SQL is unverified. | **Resolved by T3.** `ReportingRepositoryIntegrationTests` runs Flyway V1/V2 on `postgres:17.12` and verifies scope/channel/branch filtering, pagination, source watermark, `export_jobs` unique key + `ACCEPTED` status, consumer-scoped `processed_events` idempotency, and the live `JwtDecoder`. It uncovered a real SQL defect: nullable optional filters (`? IS NULL OR ...`) failed on PostgreSQL with `could not determine data type of parameter $4`; fixed in `JdbcReportingRepository` with `CAST(? AS VARCHAR)`. |
| §2.2(a), §2.2(e), §7.2: `OpenApiProxyControllerTests` only has a tautological JSON parse; no proxy success/502 tests. | **Resolved by T3.** 6 tests now exercise the controller over a real loopback JDK `HttpServer`: 200 valid document, 404 → 502, invalid JSON → 502, unreachable upstream → 502, unknown service → 404, and valid document shape. No new dependency was needed. |
| §2.2(f), §7.1, §7.2: `AccountSecurityProperties.requireUri` / `LedgerSecurityProperties.requireUri` commented out; `@MockBean` still used. | **Resolved by T1/T3.** Both `requireUri` guards restored; `AccountSecurityPropertiesTests` (4) and `LedgerSecurityPropertiesTests` (5) assert malformed/credentialed/blank URI rejection. Zero `@MockBean` occurrences remain across `src/test/java`. |
| §2.2(g), §7.1: no cross-language contract verification for the 3 frontend BFFs. | **Resolved in offline scope by T3.** `frontend/packages/api-contracts/contracts/bff-api-contracts.json` + `test/backend-schema.test.mjs` (13 tests) parse the 4 backend Java records (`AccountSummaryResponse`, `AccountBalanceResponse`, `RetailTransferRecord`, `NotificationInboxItem`) and assert exact field-list equality with the descriptor, valid sample acceptance by each frontend parser, and rejection when any frontend-required field is removed. Wired into `frontend-verify` via `npm test --workspace @corebank/api-contracts` (23 tests total). This is file-based schema verification, **not** Pact or live OpenAPI generation. |

### 12.2 T3 coverage additions by risk area

| Risk area | New / expanded tests | Boundary exercised |
|---|---|---|
| Transfer outbox → Kafka | `TransferOutboxKafkaIntegrationTests` (2): publish pending outbox event to `banking.transfer.events.v1`, assert key/payload and `PUBLISHED`/`attempt_count`/`published_at`/`last_error` state; broker failure keeps `PENDING` with durable backoff | `@EmbeddedKafka` + `postgres:17.12` + real `KafkaTemplate` |
| Notification OTP / DLT | `UserRegistrationOtpKafkaIntegrationTests` (2): `UserRegistrationOtpEvent` → salted 64-char hash, duplicate delivery idempotency; poison JSON → `.DLT` without DB side effects | `@EmbeddedKafka` + `postgres:17.12` + real consumer/producer |
| Payment `UNRESOLVED` reconcile | `PaymentReconciliationServiceTests` (3) + `PaymentControllerAuthorizationIntegrationTests` (2): 401 RFC 9457, submit/get/reconcile with `TIMEOUT` destination, outcome persistence | Mockito units + `@SpringBootTest` + `@MockitoBean JwtDecoder` + Testcontainers |
| Reporting repository & authorization | `ReportingRepositoryIntegrationTests` (4) + `ReportingEndpointAuthorizationIntegrationTests` (5): Flyway, projections, watermark, exports, `processed_events`, 401/403/200, public health | Testcontainers + `@AutoConfigureMockMvc` + `@MockitoBean JwtDecoder` |
| Audit authorization | `AuditEndpointAuthorizationIntegrationTests` (3): 401 problem JSON, `audit:read` required for search, `audit:write` required for record + persistence | Testcontainers + `@AutoConfigureMockMvc` + `@MockitoBean JwtDecoder` |
| Keycloak Admin unhappy paths | `OidcKeycloakAdminClientTests` +4: 401→`KEYCLOAK_ADMIN_UNAVAILABLE`, 409 with concurrent visibility → tolerated, 404 on enable→`KEYCLOAK_USER_NOT_FOUND` (conflict), 500 on enable→`KEYCLOAK_USER_ENABLE_FAILED` | `MockRestServiceServer` |
| Account/Ledger URI validation | `AccountSecurityPropertiesTests` (4), `LedgerSecurityPropertiesTests` (5) | Plain JUnit 5 config units |
| API docs upstream failure | `OpenApiProxyControllerTests` (2→6) | Loopback JDK `HttpServer` |
| 3 BFF schema drift | `frontend/packages/api-contracts/test/backend-schema.test.mjs` (13) | Java record source ↔ JS parser descriptor |

### 12.3 Deferred tooling (offline / no-install constraint)

The local `~/.m2/repository` cache contains **no** `jacoco-maven-plugin`, `wiremock`, `pact`, `spring-cloud-contract`, or `mockwebserver` artifacts, and Maven Central was unreachable during the offline probe (404). To keep `./mvnw -o clean verify` reproducible for both developer and clean CI checkout with no software install, the following TO-BE items remain **deferred to T4/T5** rather than being added as non-functional POMs:

- **JaCoCo** reports and risk-based module floors (§9 T4, §5, §6.2).
- **WireMock / MockWebServer** real-socket HTTP client stubs; currently covered by 12 `MockRestServiceServer` slices plus loopback JDK `HttpServer` tests (CLI + `api-docs-service`).
- **Pact JVM / Spring Cloud Contract** broker or file-based interaction contracts; currently replaced by the file-based BFF schema + OpenAPI check (T3/T5.1, §12.6).

Live OIDC/Keycloak realm, staging E2E, and DR fault injection remain outside PR CI per the approved separate-gate design (D6/D7/D10 pending).

### 12.4 T4 readiness check (2026-12-29, no implementation)

T4 was requested next, but it cannot be implemented safely within current constraints. Evidence-only readiness record:

| T4 item | Evidence (read-only) | Blocker / decision needed | Safe now? |
|---|---|---|---|
| JaCoCo report + floors (Ledger/Transfer/Identity) | `~/.m2/repository` has no `jacoco-maven-plugin` / `*jacoco*`; prior offline probe could not reach Maven Central. | Needs cached artifact or approved dependency download/install (user said no install). | No |
| WireMock/MockWebServer stubs | No cached artifacts; existing coverage uses `MockRestServiceServer` + loopback JDK `HttpServer`. | Same offline/install constraint. | No |
| Pact/contract broker | No cached Pact/Spring Cloud Contract artifacts. | Same offline/install constraint; D-contract ownership not decided. | No |
| OIDC alignment gate | `deploy/local/check-oidc-alignment.sh` (read-only) reports 5 gaps: backend issuer `http://keycloak:8180/realms/core-banking` != Keycloak `http://localhost:8180/realms/core-banking`; frontend issuer `https://auth.example.com/realms/core-banking` mismatch; realm clients `core-banking-admin`/`core-banking-teller` missing; web redirectUri non-HTTPS `http://localhost:3000/api/auth/callback/keycloak`; `LOCAL_DEV_ALLOW_HTTP=true`. | D6/D7/D10 (domain/Access/OIDC model, real realm/redirects, runtime verification). No DNS/Tunnel/secret change allowed. | Evidence only |
| DR smoke / resilience scenarios | `docs/operations/runbooks/DR_DEPENDENCY_SMOKE_TEST_PLAN.md`: DB/OIDC/downstream/rollout/restore = `NOT RUN`; broker/outbox = `BLOCKED` until broker+outbox publisher provisioned in test env. | D9 (RPO/RTO/backup owner), approved isolated test window, no destructive/production impact. | No |
| Isolated API-level broad E2E (idempotent retail transfer + notification) | Code/tests for local flows exist, but full OIDC/staging-auth path is not aligned (see gaps above); no staging realm/runner gate approved. | D6/D7/D10 + self-hosted/staging environment decision. | No (beyond existing hermetic CI tests) |

**Recommended T4 entry criteria:** (1) T3 green baseline preserved (done: 350 tests, 0 failures); (2) approved path to obtain JaCoCo/WireMock/Pact artifacts offline/approved mirror; (3) D6/D7/D10 resolved for OIDC/Access/realm; (4) D9 RPO/RTO/backup owner approved; (5) isolated non-production environment + stop conditions approved for DR smoke.

### 12.5 T4 offline slice implemented (2026-12-30, clean-env verified)

Only parts reproducible offline with existing cached Maven artifacts and no deploy/install were implemented:

| Deliverable | Files | Verification / scope |
|---|---|---|
| Hermetic test-suite baseline gate (interim coverage signal, **not** JaCoCo) | `docs/specs/testing-strategy/t4-test-baseline.json`, `.github/scripts/t4-test-baseline-check.py`, `.github/workflows/ci.yml` (`workspace-verify`) | Per-module Surefire/Failsafe execution floors, total floor **356**, 20 required high-risk test classes, zero failures/errors/skipped; writes a summary table to `GITHUB_STEP_SUMMARY`. Fails if any module/class disappears or counts regress. Updating a floor is an explicit reviewed change. |
| Cross-service `TransferFailed` event-contract check (file-based, no Pact dependency) | `docs/specs/testing-strategy/contracts/transfer-failed-event.json`, `services/notification-service/src/test/java/com/banking/platform/notification/integration/TransferFailedEventContractTests.java` (4 tests) | Asserts producer `jsonb_build_object` keys, consumer record components, topic defaults on publisher/listener, valid payload acceptance, and fail-closed rejection of incompatible `eventType`/`schemaVersion`/`failureCode`/blank `correlationId`. |
| OIDC/JWKS-unavailable axis + fail-closed security fix | `platform-error-contract/src/main/java/com/banking/platform/error/contract/ProblemBearerTokenAuthenticationPostProcessor.java`, `ErrorContractAutoConfiguration.java`, `platform-error-contract/pom.xml`, `.../ProblemBearerTokenAuthenticationPostProcessorTests.java` (1 test), `services/reporting-service/.../ReportingEndpointAuthorizationIntegrationTests.java` (+1 test) | Real defect found by the new axis: Spring Security's `JwtAuthenticationProvider` wraps `JwtException` as `AuthenticationServiceException`, which previously escaped as 500. The `BeanPostProcessor` installs `AuthenticationEntryPointFailureHandler` with `rethrowAuthenticationServiceException=false` on `BearerTokenAuthenticationFilter`, returning RFC 9457 `401 application/problem+json` + `WWW-Authenticate` without leaking the internal error. Applies to all services using `ErrorContractAutoConfiguration`; no token validation bypass. |

Clean-env verification: `./mvnw -o -B -ntp clean verify` = **356 tests** (Surefire 197, Failsafe 159), 0 failures/errors/skipped, `.env` restored intact; `python3 .github/scripts/t4-test-baseline-check.py` = PASSED.

**Explicitly not claimed as T4 passes:** JaCoCo reports/floors, WireMock/MockWebServer stubs, Pact/Spring Cloud Contract, staging/OIDC alignment, isolated broad E2E, and DR smoke scenarios (`NOT RUN` / `BLOCKED`) remain gated on §12.4 blockers. The baseline gate measures test-suite completeness, not line/branch coverage; the file-based event check is not a broker-level end-to-end verification.

### 12.6 T5.1 OpenAPI/Schema Contract Check implemented (2026-12-30, clean-env verified)

**Status: DONE (offline scope).** Scope is strictly **4 Internet Banking BFF contracts** across **3 backend services**: `account-service` (`GET /v1/accounts`, `GET /v1/accounts/{accountId}/balance`), `transfer-service` (`POST /v1/transfers/internal`, incl. required `Idempotency-Key` header and `RetailTransferRequest`/`RetailTransferRecord`), `notification-service` (`GET /v1/notifications` → `array<NotificationInboxItem>`).

| Deliverable | Files | Verification / scope |
|---|---|---|
| Shared offline OpenAPI verifier | `platform-error-contract/pom.xml` (optional `io.swagger.core.v3:swagger-models-jakarta:2.2.55`, already in `~/.m2`), `platform-error-contract/src/main/java/com/banking/platform/error/contract/OpenApiContractVerifier.java` | Parses Springdoc `/v3/api-docs` with Jackson + `OpenAPI`, resolves local `$ref` and `fieldsPath`, checks path, HTTP method, response status, request/response schema name, properties, `required` fields and required headers; finds descriptor by walking up from working dir or `-Dopenapi.contract.descriptor`. Case-insensitive enum mapping for Springdoc `SecurityScheme.type: "http"`. |
| Positive + negative unit tests | `platform-error-contract/src/test/java/com/banking/platform/error/contract/OpenApiContractVerifierTests.java` (10 tests) | 2 valid specs, 7 drift mutations (missing path, wrong method, missing status, missing response field, missing `required` entry, missing request field, header no longer required), 1 descriptor metadata check. |
| Descriptor OpenAPI metadata + Node checks | `frontend/packages/api-contracts/contracts/bff-api-contracts.json`, `frontend/packages/api-contracts/test/backend-schema.test.mjs` (+3 tests) | Adds `openapi` blocks for 4 contracts while preserving existing Java-record↔parser keys; asserts endpoint metadata, `requiredFields` parity with frontend parser requirements, and `fieldsPath` response shape. `npm test --workspace @corebank/api-contracts` = **26/26**. |
| Live `/v3/api-docs` gate in 3 existing ITs | `AccountEndpointIntegrationTests`, `TransferOutboxKafkaIntegrationTests` (+`@AutoConfigureMockMvc`), `NotificationRepositoryIntegrationTests` (+1 test each) | Reuses existing Spring context + `postgres:17.12` containers; asserts zero verifier drifts against the real descriptor. |
| Real schema drift fixed | 5 DTOs: `AccountSummaryResponse`, `AccountBalanceResponse`, `RetailTransferRequest`, `RetailTransferRecord`, `NotificationInboxItem` | Springdoc 2.10.1 emitted `required: []` for Java records although frontend parsers require those fields; added `@Schema(requiredMode = Schema.RequiredMode.REQUIRED)` on record components. |
| CI + baseline | `.github/workflows/ci.yml` (`contract-check` step `Verify OpenAPI contract descriptor and verifier (offline)`), `docs/specs/testing-strategy/t4-test-baseline.json` | Floor raised 356 → **369** (`platform-error-contract` unit 7→17, account/transfer/notification IT +1 each) and `OpenApiContractVerifierTests` added to required classes. |

Clean-env verification: `./mvnw -o -B -ntp clean verify` = **369 Java tests** (Surefire 207, Failsafe 162), 0 failures/errors/skipped; `python3 .github/scripts/t4-test-baseline-check.py` = PASSED; `npm test --workspace @corebank/api-contracts` = **26/26**; 7 CI jobs valid; `.env` restored intact. No new dependency download, no commit/push.

**Explicit limits (not claimed):** Admin/Teller BFFs have **no** contract descriptor (blocked by `BASELINE-VERIFICATION.md` OIDC/endpoint gaps); **Pact broker/versioning, Playwright browser E2E, and K6 load testing are NOT implemented**. This is file-based, spec-driven verification — not consumer-driven Pact interaction testing or live staging verification. Architecture review of `OpenApiContractVerifier` placement (currently in `platform-error-contract`) is recorded in §12.9 as analysis only; no refactor was performed.

### 12.7 Status synchronization (T0–T5 as of 2026-12-30)

| Phase / area | Status | Current evidence |
|---|---|---|
| T0 Reproduce & stabilize | **DONE** | `hermetic-check` + 3 synthetic job-scoped env vars; §1.2b/§9 |
| T1 Config & execution hygiene | **DONE** | Surefire/Failsafe split 13 POMs; zero `@MockBean`; shared `application-test.yml` still deferred |
| T2 CI pipeline refactor | **DONE** | 7 jobs in `.github/workflows/ci.yml` (not 14) |
| T3 Risk-based coverage | **DONE (offline scope)** | 350 Java / 23 Node tests at T3; corrections in §12.1 |
| T4 Coverage gates & staging E2E | **PARTIAL** — offline slice DONE; JaCoCo/WireMock/Pact/OIDC/DR **BLOCKED / NOT RUN** | §12.4, §12.5; baseline floor now 382 after T5.2 P0 recalibration |
| T5.1 OpenAPI/Schema Contract Check | **DONE** | §12.6; 369 Java / 26 Node tests at T5.1, 4 Internet Banking contracts / 3 backend services |
| T5.2 P0 File-based Interaction Fixtures | **DONE (offline scope)** | §12.10; 382 Java tests (Surefire 212 / Failsafe 170), 19 `internet-banking` Node tests, 4 shared interaction fixtures; `.env` untouched |
| T5.2 P1/P2 / Pact broker / Playwright / K6 | **BACKLOG / BLOCKED** | §12.8 P1-5–P2-7; no Pact/Playwright/K6 dependencies or targets; `OpenApiContractVerifier` refactor not done |

**Stale statements superseded:** §1.1 `74 files / 310 methods` → §1.2d `86 files / 367 methods` (369 JUnit executions); §1.2c `350 / 23` → `369 / 26`; §2.1 table and §7 per-service counts/pre-refactor gaps → §12.1 + §1.2d; §2.2(g) "no cross-language OpenAPI verification" → §12.6 (Internet Banking scope only); §5/§6.1/§6.2 Pact recommendation → OpenAPI DONE, Pact deferred; §8.1 "not implemented" → 7 jobs DONE; §8.2 `LOCAL_DEV_ALLOW_HTTP: "true"` → not adopted; §10 "Approve T0 first / defer T3–T5" → historical; §11 "14-job CI" → 7 jobs.

### 12.8 T5.2 audit & plan (2026-12-30, read-only; awaiting approval)

T5.2 — **File-based Interaction Fixtures** — was audited and planned. **No implementation, source/POM/test/workflow/config change was performed for T5.2.** It must not be started until this plan is explicitly approved.

**Scope & shape (proposed):** Internet Banking BFF ↔ the same 3 backend services as T5.1 (`account-service`, `transfer-service`, `notification-service`). One shared JSON fixture file per interaction under `docs/specs/testing-strategy/contracts/interactions/`, recording `consumer`, `provider`, `request` (`method`, `path`, `query`, required/forbidden `headers`, body schema/example), `response` (`status`, `contentType`, `schema`/`requiredFields`, example), and for failures RFC 9457 `application/problem+json` members (`type`, `code`, `title`, `detail`, `correlationId`, `traceId`, `retryable`). Provider side replays fixtures with JUnit 5 + MockMvc + Jackson + `@MockitoBean JwtDecoder`; consumer side asserts BFF call shape and pass-through with Node `node:test` + existing `@corebank/api-contracts` parsers and injected `fetch` stubs. **No Pact, broker, WireMock, browser E2E, or live infrastructure**; fits the offline / T4-closed constraint.

**Evidence base (existing interaction surfaces):** `frontend/apps/internet-banking/src/lib/backend-api.ts` (`callBackend`, `readProblem`, `backendErrorBody`), `frontend/apps/internet-banking/src/app/api/**/route.ts` (8 backend-bound routes; the 3 `/api/register/*` routes call the auth/registration endpoint directly and are out of T5.2 initial scope), `TransferController`, `AccountController`, `NotificationInboxController`, `BankingProblems`, `BankingProblemAdvice`, and the 3 service domain advices (`TransferExceptionHandler`, `AccountExceptionHandler`).

| Priority | Fixture case | Request / headers asserted | Response / problem asserted | Why first |
|---|---|---|---|---|
| **P0-1** | `POST /v1/transfers/internal` happy path + idempotency replay | `Authorization: Bearer`, `Idempotency-Key` (required, ≤255), `Content-Type: application/json`, `Accept: application/json, application/problem+json`; `RetailTransferRequest` 6 required fields (server-derived `operationType=INTERNAL`, `processingBranchId`, `currency=VND`, decimal-string `amount`) | 200 `RetailTransferRecord` (11 required fields), BFF `{ transfer }` + `Cache-Control: private, no-store`; same key replay idempotent, key reuse with different payload → 409 | Money movement; strongest existing BFF/backend coupling |
| **P0-2** | `POST /v1/transfers/internal` RFC 9457 error pass-through matrix | Same headers; 400 invalid body, 401 missing/rejected bearer, 403 denied, 404 unknown transfer, 409 conflict, 503 identity unavailable | `application/problem+json` with `type`/`code`/`correlationId`/`traceId`/`retryable` preserved by BFF (`TRANSFER.VALIDATION_FAILED`, `ACCESS_DENIED`, `TRANSFER.NOT_FOUND`, `TRANSFER.CONFLICT`, `AUTH.IDENTITY_AUTHORIZATION_UNAVAILABLE`), BFF `error` mapping (`validation_failed`, `unauthorized`, `forbidden`, `not_found`, `conflict`, `unavailable`), no raw upstream echo | T4 fail-closed 401 fix and BFF error contract must not regress |
| **P0-3** | `GET /v1/accounts` + `GET /v1/accounts/{accountId}/balance` | `Authorization: Bearer`, `Accept`, no-store; UUID path validation in BFF | 200 `{"accounts":[AccountSummaryResponse]}` / `AccountBalanceResponse`; `parseAccounts`/`parsePostedBalance` accept; missing required field → BFF 502 `invalid_response`; 401/403/503 problem pass-through | Covers 2 of 4 T5.1 contracts with real BFF envelopes |
| **P0-4** | `GET /v1/notifications?limit=` + `POST /v1/notifications/{notificationId}/read` | BFF limit regex `1..100` → 400 `validation_failed`; UUID → 404 `not_found`; `sameOriginMutation` → 403; `Authorization: Bearer` forwarded with `limit` | 200 `array<NotificationInboxItem>` / `NotificationInboxItem`; backend 404 `ResponseStatusException` converted by `BankingProblemAdvice` to `application/problem+json`; 502 `invalid_response` on malformed payload | Covers 4th T5.1 contract + mark-read mutation |
| **P1-5** | `GET /v1/transfers/internal/{transferId}` + `POST .../reconcile` | UUID guard, Bearer, no-store | 200 `RetailTransferRecord`, 404 `TRANSFER.NOT_FOUND`, 409 conflict, BFF `invalid_response` on parse failure | Adjacent BFF routes not yet in `bff-api-contracts.json` |
| **P1-6** | BFF transport / configuration fault fixtures | Missing `*_API_BASE_URL`, insecure URL, `fetch` rejection, `AbortSignal.timeout(10_000)` timeout, non-JSON 200, non-problem error content type | 503 `configuration_missing` / `configuration_invalid` / `unavailable`; 502 `invalid_response`; `{ error }` without `problem` when `Content-Type` is not JSON | No live infra needed; prevents silent error swallowing |
| **P2-7** | Correlation/security header & fixture-governance checks | `X-Correlation-Id`, `WWW-Authenticate` on 401, `Cache-Control: private, no-store`, `Accept` | `BankingProblems` `correlationId` consistent between provider problem and BFF pass-through; Node test validates every fixture against `bff-api-contracts.json` and MockMvc replays provider fixtures with zero drift | Extends T5.1 OpenAPI check from document shape to concrete interaction examples |

**Prerequisites & decisions needed before implementation (none are T4 blockers):**
1. **Fixture ownership/location:** single JSON file per interaction shared by Java provider tests and Node consumer tests (recommended) vs duplicating fixtures per side; decide directory and schema version alongside `bff-api-contracts.json`.
2. **Consumer-side test seam:** current `frontend/test/*.test.mjs` exercise pure `src/lib/*.mjs` cores, not `app/api/**/route.ts` (which import `server-only`, `next/server` and `getServerAccessToken`). Either extract the route's request/response mapping into an injectable pure module (preferred, no Next.js runtime dependency) or add a Node loader mock — confirm before writing BFF-side fixture tests.
3. **Baseline calibration:** new JUnit executions require an explicit reviewed `docs/specs/testing-strategy/t4-test-baseline.json` floor bump; `contract-check` / `frontend-verify` steps in `.github/workflows/ci.yml` wire the new tests.
4. **Explicit scope boundary:** Admin/Teller BFF descriptors are still absent (`BASELINE-VERIFICATION.md`); T5.2 starts with Internet Banking only. No Pact broker/versioning decision is required for file-based fixtures.

### 12.9 Architecture review: `OpenApiContractVerifier` coupling (2026-12-30, analysis only)

**Current shape:** `platform-error-contract/src/main/java/com/banking/platform/error/contract/OpenApiContractVerifier.java` (~230 lines) parses `/v3/api-docs` using Jackson + `io.swagger.core.v3:swagger-models-jakarta:2.2.55` (`<optional>true</optional>` in `platform-error-contract/pom.xml`), reads `frontend/packages/api-contracts/contracts/bff-api-contracts.json` by walking up from CWD or `-Dopenapi.contract.descriptor`, and exposes `verify(JsonNode, Path|JsonNode, String)` plus a `verify(OpenAPI, ...)` overload. Callers: 10 unit tests in `platform-error-contract`, 1 live `/v3/api-docs` assertion each in 3 service integration tests, and the `contract-check` CI step (`./mvnw -B -ntp -f platform-error-contract/pom.xml verify`).

**Coupling & ownership findings (review only, no refactor):**
- **Responsibility mismatch:** `platform-error-contract/pom.xml` defines its scope as "Shared RFC 9457 error contract, correlation/trace context, security error handlers and HTTP client defaults. Contains NO business/domain exceptions." A frontend-owned OpenAPI descriptor verifier is a test/contract tool, not an RFC 9457 runtime contract; it is packaged in the production JAR of all 13 services that depend on the module.
- **Hidden runtime dependency on callers:** `swagger-models-jakarta` is `<optional>true</optional>`, so it is not transitive. The 3 current consumers happen to receive it transitively via `springdoc-openapi-starter-webmvc-ui:2.10.1` (declared in their POMs). A 4th service without springdoc invoking the verifier would fail with `NoClassDefFoundError` on `io.swagger.v3.oas.models.OpenAPI` despite compiling cleanly (the `JsonNode` entry signatures do not expose Swagger types, but the implementation does); the public `verify(OpenAPI, ...)` overload also leaks the Swagger type into the API.
- **CWD-coupled descriptor lookup:** `resolveDescriptorPath()` relies on the descriptor path relative to the working directory plus a JVM system property; it is not injectable per test, so CI must always run from a directory that can walk up to repo root (true for current `-f` steps, fragile for containerized/isolated runs).

**Placement options & Maven/CI impact:**

| Option | Change footprint | Pros | Cons |
|---|---|---|---|
| **A. Keep in `platform-error-contract` (status quo)** | Zero | No reactor/CI/baseline churn; 3 service POMs unchanged; offline green today | Responsibility drift; test tooling in shared production artifact; optional-dep trap for non-springdoc callers; CWD lookup |
| **B. New `platform-contract-verifier` module (recommended target)** | 17th module in root `pom.xml`; move verifier + 10 tests; 3 services add a **test-scoped** dependency; update `contract-check` verify/install steps, `unit-test` matrix, baseline JSON, §11 references | Clean ownership, no production bloat, natural home for T5.2 interaction-fixture verification; explicit dependency instead of implicit springdoc transitive | One-time POM/CI/baseline churn and full offline re-verification; descriptor path should become an injected `Path` |
| **C. Node-only verifier in `@corebank/api-contracts`** | Extend `backend-schema.test.mjs` to consume exported `/v3/api-docs` JSON | Keeps Java shared contract pure; single language for descriptor | Requires exporting OpenAPI snapshots from Maven into CI artifacts; loses direct assertion inside Spring context; extra pipeline ordering |
| **D. Copy verifier into each service's `src/test/java`** | ~230 lines × 3 services | No shared module | Duplicate logic and drift; reject |

**Recommendation:** **Option B** as the target once T5.2 is approved (its interaction-fixture checks will share descriptor/path logic), with the public API kept `JsonNode`-only or with `swagger-models-jakarta` at compile scope in the new module, and `resolveDescriptorPath()` replaced by an injectable `Path`. **Do not refactor in this pass:** T5.1 is green, offline-verified, and uncommitted; Option A is safe short-term because the dependency is optional and all 3 consumers already have Swagger models via springdoc. Applying Option B requires re-running `./mvnw -o -B -ntp clean verify`, the baseline gate, and `npm test --workspace @corebank/api-contracts` on the new reactor shape.

### 12.10 T5.2 P0 implemented (2026-12-31, clean-env verified)

**Status: DONE (offline P0 scope only).** P1-5, P1-6, P2-7, Pact, Playwright, K6 and the `OpenApiContractVerifier` refactor (§12.9 Option B) remain **out of scope / backlog**.

**Consumer-side test seam (approved):** no Next.js runtime, no new dependencies, no route semantic drift.
- `frontend/apps/internet-banking/src/lib/bff-interactions.mjs` — pure ESM module importing only `@corebank/api-contracts`, `@corebank/auth-utils/secure-url` and `./request-validation.mjs`; exports `callBackendCore({ env, fetchImpl }, ...)` and the 5 data-only P0 handlers (`accountsInteraction`, `balanceInteraction`, `internalTransferInteraction`, `notificationsInteraction`, `notificationReadInteraction`) returning `{ status, body, headers }` with `Cache-Control: private, no-store`.
- `frontend/apps/internet-banking/src/lib/bff-interactions.d.mts` — TS declarations preserving `tsc --noEmit --strict` + ESLint.
- `frontend/apps/internet-banking/src/lib/backend-api.ts` — thin adapter delegating to `callBackendCore` while keeping all exports (`callBackend`, `backendErrorBody`, `sameOriginMutation`, `isUuid`, `isValidTransferInput`) so P1 routes are untouched.
- 5 P0 `app/api/**/route.ts` adapters (`accounts`, `accounts/[accountId]/balance`, `transfers/internal`, `notifications`, `notifications/[notificationId]/read`) call `getServerAccessToken()` + pure handler → `NextResponse.json(...)`.

**Shared file-based fixtures** (`docs/specs/testing-strategy/contracts/interactions/`; no broker/network): `p0-internal-transfer-happy.json`, `p0-internal-transfer-problems.json`, `p0-accounts-balance.json`, `p0-notifications.json`. Each case carries consumer input/request/expected BFF result alongside a `provider` MockMvc trigger/expectation; Node `node:test` (`frontend/apps/internet-banking/test/bff-interactions.test.mjs`, 15 fixture-driven + 4 guard cases) and 3 JUnit integration test classes read the same files (overridable via `-Dt5.2.interaction.fixture.dir`).

**Provider-side replay (existing Spring/Testcontainers contexts, zero new containers/JARs):** `AccountEndpointIntegrationTests` (+1), `TransferRepositoryIntegrationTests` (+1, `@AutoConfigureMockMvc`, `@MockitoBean AccountEligibilityClient`/`LedgerExecutionClient`), `NotificationRepositoryIntegrationTests` (+1). All 4 P0 groups covered: happy/idempotent replay, RFC 9457 pass-through matrix (400/401/403/404/409/503), accounts + balance, notifications limit/read guards and 502 `invalid_response`.

**Approved minimal out-of-plan fixes (explicitly reviewed with user):**
1. `callBackendCore` built the target URL by assigning `base.pathname = ...${path}`, which percent-encoded `?` in `/v1/notifications?limit=50` as `%3F` and silently dropped `limit` on the provider. Now uses `new URL(..., base)` so query strings are preserved.
2. `services/ledger-service/.../LedgerSecurityProperties.java` had its `requireUri` validation commented out in HEAD while `LedgerSecurityPropertiesTests.rejectsInvalidOrCredentialedUris` expects rejection; restored the validation body so the clean-env full reactor is green again.

**Documented current provider limitation (fixture records AS-IS, no production change):** `POST /v1/notifications/{notificationId}/read` for an unknown ID raises `ResponseStatusException`, which Spring MVC handles before `BankingProblemAdvice.responseStatus`; the 404 `application/problem+json` therefore has `type: about:blank` and lacks `code`/`retryable` in the body (`X-Correlation-Id` header is still present). `p0-notifications.json` records this exact shape and `NotificationRepositoryIntegrationTests` asserts it. Fixing it in production is deferred.

**Offline verification evidence (clean-env: `.env` moved away + trap restore; synthetic `KEYCLOAK_ISSUER_URI`, `KEYCLOAK_JWK_SET_URI`, `KAFKA_BOOTSTRAP_SERVERS`):**
- `./mvnw -o -B -ntp clean verify` → **BUILD SUCCESS**: 382 JUnit tests (Surefire 212 / Failsafe 170), 0 failures/errors/skipped.
- `python3 .github/scripts/t4-test-baseline-check.py` → **PASSED** (floor explicitly recalibrated 369 → 382 in `docs/specs/testing-strategy/t4-test-baseline.json`, required high-risk class list extended to 24 including all 3 P0 replay classes).
- `npm test --workspace @corebank/api-contracts` → 30/30 (26 T5.1 tests + 4 from pre-existing untracked `account-opening.test.mjs`, untouched); `npm test --workspace internet-banking` → 19/19; `npm run lint --workspace internet-banking` → 0 errors (2 pre-existing warnings in `account-directory.tsx`); `npm run typecheck --workspace internet-banking` → pass.
- `.github/workflows/ci.yml` unchanged: `node --test` auto-discovers `test/*.test.mjs`; Surefire/Failsafe auto-discover the modified `*IntegrationTests.java`.
