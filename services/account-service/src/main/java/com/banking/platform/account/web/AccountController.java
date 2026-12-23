package com.banking.platform.account.web;

import com.banking.platform.account.application.AccountService;
import com.banking.platform.account.application.AccountBalanceService;
import com.banking.platform.account.application.AccountAuthorizationService;
import com.banking.platform.account.domain.AccountBalanceResponse;
import com.banking.platform.account.domain.AccountResponse;
import com.banking.platform.account.domain.AccountListResponse;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ResponseStatus;

@RestController
@RequestMapping("/v1/accounts")
public class AccountController {
    private final AccountService service;
    private final AccountAuthorizationService authorization;
    private final AccountBalanceService balanceService;

    public AccountController(AccountService service,
                             AccountAuthorizationService authorization,
                             AccountBalanceService balanceService) {
        this.service = service;
        this.authorization = authorization;
        this.balanceService = balanceService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse create(@RequestBody CreateAccountRequest request,
                                  @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                                  @RequestHeader(value = "X-Correlation-Id", defaultValue = "none") String correlationId,
                                  @AuthenticationPrincipal Jwt jwt) {
        authorization.requireCreate(jwt, request.partyId());
        return service.create(request, actor(jwt), idempotencyKey, correlationId);
    }

    @GetMapping
    public AccountListResponse list(@AuthenticationPrincipal Jwt jwt) {
        UUID partyId = authorization.requireList(jwt);
        return service.listForParty(partyId);
    }

    @GetMapping("/{accountId}")
    public AccountResponse get(@PathVariable UUID accountId,
                               @AuthenticationPrincipal Jwt jwt) {
        AccountResponse account = service.get(accountId);
        authorization.requireRead(jwt, account);
        return account;
    }

    @GetMapping("/{accountId}/balance")
    public AccountBalanceResponse balance(
            @PathVariable UUID accountId,
            @RequestHeader(value = "X-Correlation-ID", defaultValue = "none") String correlationId,
            @AuthenticationPrincipal Jwt jwt) {
        return balanceService.getBalance(accountId, jwt, correlationId);
    }


    @PostMapping("/{accountId}/block")
    public AccountResponse block(@PathVariable UUID accountId,
                                 @RequestBody(required = false) StateChangeRequest request,
                                 @RequestHeader(value = "X-Actor", defaultValue = "unknown") String actor,
                                 @RequestHeader(value = "X-Correlation-Id", defaultValue = "none") String correlationId,
                                 @AuthenticationPrincipal Jwt jwt) {
        AccountResponse account = service.get(accountId);
        authorization.requireManage(jwt, account);
        return service.block(accountId, request, actor, correlationId);
    }

    @PostMapping("/{accountId}/unblock")
    public AccountResponse unblock(@PathVariable UUID accountId,
                                   @RequestBody(required = false) StateChangeRequest request,
                                   @RequestHeader(value = "X-Actor", defaultValue = "unknown") String actor,
                                   @RequestHeader(value = "X-Correlation-Id", defaultValue = "none") String correlationId,
                                   @AuthenticationPrincipal Jwt jwt) {
        AccountResponse account = service.get(accountId);
        authorization.requireManage(jwt, account);
        return service.unblock(accountId, request, actor, correlationId);
    }

    private String actor(Jwt jwt) {
        return jwt.getIssuer() + "/" + jwt.getSubject();
    }
}
