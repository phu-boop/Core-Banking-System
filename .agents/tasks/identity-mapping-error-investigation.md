# Identity Mapping Error Investigation Report

## Summary Answer

**When a valid JWT is presented but no internal identity mapping exists, the system throws a proper error.** The identity-service throws `AccessDeniedException`, which propagates through the `SecurityFilterChain`'s `ProblemAccessDeniedHandler` and returns HTTP **403** with an RFC 9457 `application/problem+json` body using error code `AUTH.ACCESS_DENIED`. This behavior is consistent across all services.

However, there is an **inconsistency gap in the corporate-service** related to `IdentityServiceUnavailableException` (the mapping infrastructure being unavailable, not missing), and the **transfer-service** and **branch-service** do not have an explicit `@ExceptionHandler(AccessDeniedException.class)` in their `@RestControllerAdvice` — they fall back on the `SecurityFilterChain`-level handler, which produces a less specific problem body than the corporate-service's explicit handler.

---

## Evidence

### 1. Where identity mapping is performed

**Identity service** — the authoritative mapping lives in `IdentityPrincipalService.java`:

```
services/identity-service/src/main/java/com/banking/platform/identity/application/IdentityPrincipalService.java
  method: resolve(String issuer, String subject)   line ~25
  method: resolveReference(String issuer, String subject)   line ~56
  method: resolveReference(UUID userId)   line ~65
```

The service calls `identityMappingRepository.findByIssuerAndSubject(issuer, subject)` to look up the Keycloak subject. If the mapping is absent or the status is not `ACTIVE`, it throws `AccessDeniedException("Identity mapping is not active")` (lines ~39, ~59, ~70).

Consuming services each have an `IdentityPrincipalClient` that calls the identity service's `/v1/identity/me` endpoint, forwarding the user's JWT:

| Service | Client class | Call method |
|---|---|---|
| account-service | `account/integration/IdentityPrincipalClient.java` | `currentPrincipal(accessToken)` |
| transfer-service | `transfer/integration/IdentityPrincipalClient.java` | `get(accessToken)` |
| party-service | `party/integration/IdentityPrincipalClient.java` | `currentPrincipalcurrentPrincipal(accessToken)` |
| branch-service | `branch/integration/IdentityPrincipalClient.java` | `currentPrincipal(accessToken)` |
| corporate-service | `corporate/integration/OidcIdentityPrincipalClient.java` | `resolve(issuer, subject)` (service-to-service, not on behalf of user JWT) |

Each consuming client hits `/v1/identity/me` and passes the user's bearer token. That endpoint is handled by `IdentityPrincipalController.currentPrincipal()` which calls `IdentityPrincipalService.resolve()`.

### 2. What happens when no mapping is found

**In the identity service (the source):**

`IdentityPrincipalService.resolve()` at line ~39:
```java
if (mapping.isEmpty() || mapping.get().status() != IdentityStatus.ACTIVE) {
    identityMappingRepository.recordResolutionAudit(
            "UNKNOWN", "IDENTITY_PRINCIPAL_RESOLVE", resourceId, "DENIED", correlationId);
    throw new AccessDeniedException("Identity mapping is not active");
}
```

This `AccessDeniedException` propagates from the service through the controller and is caught by `ExceptionTranslationFilter` on the identity service's `SecurityFilterChain`, which routes it to `ProblemAccessDeniedHandler`:

```java
// platform-error-contract/src/main/java/com/banking/platform/error/contract/ProblemAccessDeniedHandler.java
public void handle(...) throws IOException {
    var problem = BankingProblems.of(
            HttpStatus.FORBIDDEN, ErrorCodes.ACCESS_DENIED,
            "Forbidden", "Access to this operation is denied.", request.getRequestURI());
    ProblemJson.write(response, HttpStatus.FORBIDDEN.value(), problem);
}
```

The identity service returns **HTTP 403** with body:
```json
{
  "type": "https://problems.core-banking.internal/v1/auth/access-denied",
  "status": 403,
  "title": "Forbidden",
  "detail": "Access to this operation is denied.",
  "code": "AUTH.ACCESS_DENIED",
  "correlationId": "<uuid>",
  "retryable": false,
  "instance": "/v1/identity/me"
}
```

The audit record is written with `actor = "UNKNOWN"` and `result = "DENIED"`.

**In consuming services (account-service, transfer-service, party-service, branch-service):**

Each `IdentityPrincipalClient` catches the HTTP 403 response from the identity service and re-throws it as `AccessDeniedException`:

```java
// account-service IdentityPrincipalClient.java line ~57
} catch (RestClientResponseException exception) {
    if (exception.getStatusCode() == HttpStatus.FORBIDDEN) {
        throw new AccessDeniedException("Identity mapping is not active");
    }
    throw new IdentityServiceUnavailableException(exception);
}
```

This `AccessDeniedException` is then:
- In **account-service**: not handled by `AccountExceptionHandler`, so it propagates to the `SecurityFilterChain`'s `ProblemAccessDeniedHandler` → HTTP 403, `AUTH.ACCESS_DENIED`.
- In **transfer-service**: not handled by `TransferExceptionHandler`, same path → HTTP 403, `AUTH.ACCESS_DENIED`.
- In **party-service**: not handled by `PartyExceptionHandler`, same path → HTTP 403, `AUTH.ACCESS_DENIED`.
- In **branch-service**: not handled by `BranchExceptionHandler`, same path → HTTP 403, `AUTH.ACCESS_DENIED`.
- In **corporate-service**: explicitly handled in `CorporateExceptionHandler` via `@ExceptionHandler(AccessDeniedException.class)` → HTTP 403, `AUTH.ACCESS_DENIED`.

All paths produce HTTP 403. The result is not a silent failure, not a 500, and not wrong data.

### 3. Consistency across services

The behavior is **mostly consistent** but the mechanism differs by service:

| Service | `AccessDeniedException` handled by | Returns |
|---|---|---|
| identity-service | `SecurityFilterChain` → `ProblemAccessDeniedHandler` | 403 `AUTH.ACCESS_DENIED` |
| account-service | `SecurityFilterChain` → `ProblemAccessDeniedHandler` | 403 `AUTH.ACCESS_DENIED` |
| transfer-service | `SecurityFilterChain` → `ProblemAccessDeniedHandler` | 403 `AUTH.ACCESS_DENIED` |
| party-service | `SecurityFilterChain` → `ProblemAccessDeniedHandler` | 403 `AUTH.ACCESS_DENIED` |
| branch-service | `SecurityFilterChain` → `ProblemAccessDeniedHandler` | 403 `AUTH.ACCESS_DENIED` |
| corporate-service | `CorporateExceptionHandler` `@ExceptionHandler` | 403 `AUTH.ACCESS_DENIED` |

The corporate-service explicitly catches `AccessDeniedException` in its `@RestControllerAdvice`, while all other services rely on the security filter's `ProblemAccessDeniedHandler`. Both produce the same error code and HTTP status, but the `detail` message differs: the filter-level handler always says `"Access to this operation is denied."` regardless of which permission was missing; the corporate-service handler also says this. In practice this is not a functional difference.

### 4. RFC 9457 error code used

- Error code for a missing or inactive identity mapping: **`AUTH.ACCESS_DENIED`** (defined as `ErrorCodes.ACCESS_DENIED = "AUTH.ACCESS_DENIED"` in `platform-error-contract/.../ErrorCodes.java`).
- Problem type URI: `https://problems.core-banking.internal/v1/auth/access-denied`.
- HTTP status: **403 Forbidden**.

There is no dedicated `AUTH.IDENTITY_NOT_PROVISIONED` or similar code — the system reuses the generic access-denied code for this case. The same code is used for other authorization failures (e.g., missing permission grants), so a client cannot distinguish "user has no internal record" from "user has a record but lacks the required permission" from the error code alone.

### 5. Services affected by any missing error handling

No service silently ignores a missing identity mapping. However, the following secondary issues exist:

**Transfer-service (`IdentityServiceUnavailableException`):** `TransferExceptionHandler` has an `@ExceptionHandler(IdentityServiceUnavailableException.class)` mapping → HTTP 503 `AUTH.IDENTITY_AUTHORIZATION_UNAVAILABLE`. This is handled correctly.

**Corporate-service (`IdentityServiceUnavailableException`):** `CorporateExceptionHandler` has an `@ExceptionHandler(IdentityServiceUnavailableException.class)` mapping → HTTP 503 `AUTH.IDENTITY_AUTHORIZATION_UNAVAILABLE`. This is handled correctly.

**Branch-service (`AccessDeniedException`):** `BranchExceptionHandler` has no `@ExceptionHandler(AccessDeniedException.class)`. The exception reaches `ProblemAccessDeniedHandler`, which still produces the correct RFC 9457 403. But it means the `detail` body is not specific to the branch operation.

**Account-service (`AccessDeniedException`):** Same situation as branch-service — no explicit handler in `AccountExceptionHandler`, falls to the filter-level handler.

### 6. SecurityFilterChain and `@PreAuthorize` guards

Every service configures a `SecurityFilterChain` that requires authentication on all endpoints (except `/actuator/health` and `/v3/api-docs`):

```java
// example from account-service AccountSecurityConfiguration.java
.authorizeHttpRequests(authorize -> authorize
    .requestMatchers("/actuator/health", "/actuator/health/**",
                     "/v3/api-docs", "/v3/api-docs/**").permitAll()
    .anyRequest().authenticated())
```

This means:
- An **unauthenticated** request (no JWT or invalid JWT) is rejected **before** identity mapping is attempted → HTTP 401, `AUTH.INVALID_TOKEN`.
- Only a **valid, properly-signed JWT** passes the filter and reaches the controller. Only then does the identity mapping lookup occur.

The identity service also has `@EnableMethodSecurity` and uses `@PreAuthorize("hasAuthority('identity-principal-resolver')")` on its internal endpoints (lines ~51, ~58 in `IdentityPrincipalController`), which guards service-to-service calls.

For end-user endpoints such as `GET /v1/identity/me`, there is no `@PreAuthorize` — the guard is the `accessDeniedHandler` on the `SecurityFilterChain`.

### 7. Integration test coverage

The identity service has an integration test that explicitly covers the missing-mapping scenario:

```
services/identity-service/src/test/java/com/banking/platform/identity/web/IdentityPrincipalEndpointIntegrationTests.java
  method: deniesUnknownAndDisabledMappingsWithTheSameStatus()
```

This test sets up tokens for `"unknown-subject"` (no row in `user_identity`) and `"disabled-subject"` (row with `status = 'DISABLED'`), calls `GET /v1/identity/me`, and asserts:
- HTTP 403 for both.
- The audit table records `actor = 'UNKNOWN'` and `result = 'DENIED'` for both.

There is **no integration test** in account-service or transfer-service that sends a valid JWT where the identity service responds 403 (simulating no internal mapping) and asserts that the consuming service also returns 403. The existing tests in `AccountEndpointIntegrationTests` mock `identityPrincipalClient` at the Java level and test `AccessDeniedException` being thrown, but they do not test the HTTP response shape returned to the caller when the exception propagates through the filter.

The `IdentityPrincipalClientTests` unit tests in account-service and transfer-service (e.g., `rejectsIdentityServiceForbiddenResponse` in account-service's `IdentityPrincipalClientTests.java` line ~94) confirm that the client throws `AccessDeniedException` on a 403, but they don't test the full HTTP response from the outer service.

---

## Conclusions

1. **Missing identity mapping does NOT silently fail.** The identity service throws `AccessDeniedException`, records a `DENIED` audit entry, and returns HTTP 403 RFC 9457 with code `AUTH.ACCESS_DENIED`.

2. **Consuming services correctly propagate the 403.** Each `IdentityPrincipalClient` re-throws `AccessDeniedException` on a 403 from the identity service, and all services have `ProblemAccessDeniedHandler` wired into their `SecurityFilterChain`, ensuring the caller receives a well-formed problem+json 403.

3. **Error code is too generic.** `AUTH.ACCESS_DENIED` is used both for "no identity provisioning" and for "identity found but lacks permission". A dedicated code such as `AUTH.IDENTITY_NOT_PROVISIONED` would let clients distinguish the two cases.

4. **Account-service and branch-service do not explicitly handle `AccessDeniedException` in their `@RestControllerAdvice`.** They rely on `SecurityFilterChain`'s filter-level handler. This works correctly but means those services can't add mapping-specific log statements or enrich the detail message.

5. **No end-to-end integration test** in account-service or transfer-service exercises the specific path of "valid JWT, no internal mapping → consuming service returns 403". The test exists only in the identity service itself.

---

## Recommendations (do not implement)

1. **Add a dedicated error code** `AUTH.IDENTITY_NOT_PROVISIONED` to `ErrorCodes.java` and use it in `IdentityPrincipalService.resolve()` to distinguish "not provisioned" from "access denied on a provisioned user". This requires a new code in `platform-error-contract` and updated handling in the identity service's `IdentitySecurityConfiguration` (or a new `@ExceptionHandler` in an identity exception handler).

2. **Add explicit `@ExceptionHandler(AccessDeniedException.class)` in account-service and transfer-service** `@RestControllerAdvice` classes (following the corporate-service pattern) so they can log mapping failures with correlation IDs and produce a service-specific `detail` message.

3. **Add end-to-end WebMVC/MockMVC tests** in account-service and transfer-service that mock `IdentityPrincipalClient.currentPrincipal()` to throw `AccessDeniedException` (simulating a 403 from the identity service) and assert the outer service returns HTTP 403 with an `application/problem+json` body containing `"code": "AUTH.ACCESS_DENIED"`.
