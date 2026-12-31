package com.banking.platform.account.web;

import com.banking.platform.account.application.AccountLifecycleService;
import com.banking.platform.account.domain.AccountLifecycleListResponse;
import com.banking.platform.account.domain.AccountLifecycleResponse;
import com.banking.platform.account.domain.AccountOpeningStatus;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/account-lifecycle-requests")
public class AccountLifecycleController {
    private final AccountLifecycleService service;

    public AccountLifecycleController(AccountLifecycleService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountLifecycleResponse create(
            @RequestBody CreateAccountLifecycleRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = "X-Correlation-Id", defaultValue = "none") String correlationId,
            @AuthenticationPrincipal Jwt jwt) {
        return service.createRequest(request, jwt, idempotencyKey, correlationId);
    }

    @GetMapping("/{requestId}")
    public AccountLifecycleResponse get(
            @PathVariable UUID requestId,
            @AuthenticationPrincipal Jwt jwt) {
        return service.get(requestId, jwt);
    }

    @GetMapping
    public AccountLifecycleListResponse list(
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) AccountOpeningStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {
        return service.list(branchId, status, page, size, jwt);
    }

    @PostMapping("/{requestId}/decisions")
    public AccountLifecycleResponse decide(
            @PathVariable UUID requestId,
            @RequestBody AccountOpeningDecisionRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = "X-Correlation-Id", defaultValue = "none") String correlationId,
            @AuthenticationPrincipal Jwt jwt) {
        return service.decide(requestId, request, jwt, idempotencyKey, correlationId);
    }
}
