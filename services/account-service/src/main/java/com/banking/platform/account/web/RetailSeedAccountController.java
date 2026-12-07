package com.banking.platform.account.web;

import com.banking.platform.account.application.AccountAuthorizationService;
import com.banking.platform.account.application.AccountService;
import com.banking.platform.account.domain.AccountResponse;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/v1/accounts/retail-seeds")
public class RetailSeedAccountController {
    private static final Logger log = LoggerFactory.getLogger(RetailSeedAccountController.class);

    private final AccountAuthorizationService authorization;
    private final AccountService service;

    public RetailSeedAccountController(AccountAuthorizationService authorization, AccountService service) {
        this.authorization = authorization;
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse create(
            @RequestBody RetailSeedAccountRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = "X-Correlation-ID", defaultValue = "none") String correlationId,
            @AuthenticationPrincipal Jwt jwt) {
        log.info("Retail seed account request received: correlationId={}", correlationId);
        authorization.requireRetailSeedCreate(jwt);
        AccountResponse response = service.createRetailSeed(
                request == null ? null : request.seedCode(),
                request == null ? null : request.partyId(),
                actor(jwt), idempotencyKey, correlationId);
        log.info("Retail seed account request completed: correlationId={}", correlationId);
        return response;
    }

    private String actor(Jwt jwt) {
        return jwt.getIssuer() + "/" + jwt.getSubject();
    }

    public record RetailSeedAccountRequest(String seedCode, UUID partyId) {}
}
