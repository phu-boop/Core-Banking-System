# Review: Fix three identity-mapping error handling gaps

## Commit reviewed
`2b1ccbe` — fix(identity): dedicated IDENTITY_NOT_PROVISIONED code, explicit AccessDeniedException handlers, integration tests

---

## Gap 1 — Dedicated error code AUTH.IDENTITY_NOT_PROVISIONED

**ErrorCodes.java** — `IDENTITY_NOT_PROVISIONED = "AUTH.IDENTITY_NOT_PROVISIONED"` added at the correct position in the catalog. ✓

**BankingProblems.java** — `identityNotProvisioned(HttpServletRequest)` factory method added, delegates to `response(HttpStatus.FORBIDDEN, ErrorCodes.IDENTITY_NOT_PROVISIONED, ...)`. Correct status and code. ✓

**IdentityNotProvisionedException.java** — New class in `com.banking.platform.identity.application`, extends `AccessDeniedException`. Single-argument constructor delegates to `super(message)`. ✓

**IdentityPrincipalService.java** — All three `throw new AccessDeniedException("Identity mapping is not active")` sites replaced with `throw new IdentityNotProvisionedException(...)`. The existing `@Transactional(noRollbackFor = AccessDeniedException.class)` on `resolve()` still covers the subclass, so the audit write is not rolled back. ✓

**IdentityExceptionHandler.java** — New `@RestControllerAdvice` in the `identity-service` web package. Handles `IdentityNotProvisionedException.class`, calls `BankingProblems.identityNotProvisioned(request)`. Spring MVC's `ExceptionHandlerExceptionResolver` picks the most specific exception type match first, so this handler wins over the `AccessDeniedException` handler in `BankingSecurityProblemAdvice` (which is ordered at `LOWEST_PRECEDENCE - 1`) even though `IdentityExceptionHandler` carries no explicit `@Order`. ✓

**BankingSecurityProblemAdvice and ProblemAccessDeniedHandler** — not in the diff; unchanged. ✓

---

## Gap 2 — Explicit AccessDeniedException handler

**AccountExceptionHandler** — `@ExceptionHandler(AccessDeniedException.class)` added, returns `HTTP 403 / AUTH.ACCESS_DENIED` using `BankingProblems.response(...)`. ✓

**BranchExceptionHandler** — same pattern added. ✓

**TransferExceptionHandler** — same pattern added (package-private visibility consistent with pre-existing handlers in that class). ✓

---

## Gap 3 — Integration tests

**AccountEndpointIntegrationTests.returnsAccessDeniedWhenIdentityMappingIsMissing()** — `@SpringBootTest(webEnvironment = RANDOM_PORT)` test. Mocks `identityPrincipalClient.currentPrincipal("test-token")` to throw `AccessDeniedException`. Calls `GET /v1/accounts` with `Bearer test-token`. Asserts HTTP 403, `Content-Type: application/problem+json`, and `code == "AUTH.ACCESS_DENIED"`. ✓

**TransferRepositoryIntegrationTests.returnsAccessDeniedWhenIdentityMappingIsMissing()** — also a `@SpringBootTest(webEnvironment = RANDOM_PORT)` test (class uses `TestRestTemplate`). Inserts a transfer record, mocks `identityPrincipalClient.get("missing-identity-token")` to throw `AccessDeniedException`, sends `GET /v1/transfers/{id}` with that bearer token. Asserts HTTP 403, `application/problem+json`, and `code == "AUTH.ACCESS_DENIED"`. The token value threaded from `setBearerAuth("missing-identity-token")` through the JWT helper (which calls `Jwt.withTokenValue("missing-identity-token")`) to `identityPrincipalClient.get(jwt.getTokenValue())` is consistent. ✓

No test was added to identity-service (it already has `deniesUnknownAndDisabledMappingsWithTheSameStatus()`). ✓

---

## Build evidence
Commit message records: `./mvnw -B -ntp verify — all 17 reactor modules passed`. Required verification is present.

---

## Verdict
No blockers. All three gaps are addressed exactly as specified. No unasked-for behavior was introduced.
