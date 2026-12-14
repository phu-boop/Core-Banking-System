package com.banking.platform.account.web;

import com.banking.platform.account.application.AccountService;
import com.banking.platform.account.application.AccountAuthorizationService;
import com.banking.platform.account.domain.AccountEligibilityResponse;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/v1/accounts")
public class AccountEligibilityController {
    private final AccountService service;
    private final AccountAuthorizationService authorization;

    public AccountEligibilityController(
            AccountService service,
            AccountAuthorizationService authorization) {
        this.service = service;
        this.authorization = authorization;
    }

    @GetMapping("/{accountId}/eligibility")
    public AccountEligibilityResponse eligibility(
            @PathVariable UUID accountId,
            @AuthenticationPrincipal Jwt jwt) {
        authorization.requireRead(jwt, service.get(accountId));
        return service.eligibility(accountId);
    }
}
