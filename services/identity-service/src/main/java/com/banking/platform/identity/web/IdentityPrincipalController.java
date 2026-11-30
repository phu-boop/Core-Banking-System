package com.banking.platform.identity.web;

import com.banking.platform.identity.application.IdentityPrincipalService;
import com.banking.platform.identity.domain.IdentityPrincipalResponse;
import com.banking.platform.identity.domain.PrivateIdentityPrincipalResponse;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController
public class IdentityPrincipalController {

    private final IdentityPrincipalService identityPrincipalService;

    public IdentityPrincipalController(IdentityPrincipalService identityPrincipalService) {
        this.identityPrincipalService = identityPrincipalService;
    }

    @GetMapping("/v1/identity/me")
    public IdentityPrincipalResponse currentPrincipal(@AuthenticationPrincipal Jwt jwt) {
        return identityPrincipalService.resolve(jwt.getIssuer().toString(), jwt.getSubject());
    }

    @PostMapping("/internal/v1/principals:resolve")
    @PreAuthorize("hasAuthority('identity-principal-resolver')")
    public PrivateIdentityPrincipalResponse resolveReference(
            @RequestBody PrincipalResolveRequest request) {
        if (request == null || request.issuer() == null || request.issuer().isBlank()
                || request.subject() == null || request.subject().isBlank()) {
            throw new IllegalArgumentException("issuer and subject are required");
        }
        return identityPrincipalService.resolveReference(request.issuer(), request.subject());
    }

    @GetMapping("/internal/v1/principals/{userId}")
    @PreAuthorize("hasAuthority('identity-principal-resolver')")
    public PrivateIdentityPrincipalResponse principalReference(@PathVariable UUID userId) {
        return identityPrincipalService.resolveReference(userId);
    }

    public record PrincipalResolveRequest(String issuer, String subject) {}
}
