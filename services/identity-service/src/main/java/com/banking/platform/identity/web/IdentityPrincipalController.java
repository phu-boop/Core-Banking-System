package com.banking.platform.identity.web;

import com.banking.platform.identity.application.IdentityPrincipalService;
import com.banking.platform.identity.application.IdentityUserDirectoryService;
import com.banking.platform.identity.domain.IdentityPrincipalResponse;
import com.banking.platform.identity.domain.IdentityStatus;
import com.banking.platform.identity.domain.PrivateIdentityPrincipalResponse;
import com.banking.platform.identity.domain.IdentityUserDirectoryResponse;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class IdentityPrincipalController {

    private final IdentityPrincipalService identityPrincipalService;
    private final IdentityUserDirectoryService identityUserDirectoryService;

    public IdentityPrincipalController(
            IdentityPrincipalService identityPrincipalService,
            IdentityUserDirectoryService identityUserDirectoryService) {
        this.identityPrincipalService = identityPrincipalService;
        this.identityUserDirectoryService = identityUserDirectoryService;
    }

    @GetMapping("/v1/identity/me")
    public IdentityPrincipalResponse currentPrincipal(@AuthenticationPrincipal Jwt jwt) {
        return identityPrincipalService.resolve(jwt.getIssuer().toString(), jwt.getSubject());
    }

    @GetMapping("/v1/identity/users")
    @PreAuthorize("hasAuthority('core-banking-web:user-directory-reader')")
    public IdentityUserDirectoryResponse userDirectory(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) UUID userId,
            @RequestParam(defaultValue = "0") int offset,
            @RequestParam(defaultValue = "50") int limit) {
        if (offset < 0 || offset > 10_000 || limit < 1 || limit > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "offset must be 0..10000 and limit must be 1..100");
        }
        return identityUserDirectoryService.search(
                jwt.getIssuer().toString(), jwt.getSubject(), userId, offset, limit);
    }

    @GetMapping("/v1/identity/admin/users")
    @PreAuthorize("hasAuthority('identity-admin-directory-reader')")
    public IdentityUserDirectoryResponse adminUserDirectory(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) IdentityStatus status,
            @RequestParam(defaultValue = "0") int offset,
            @RequestParam(defaultValue = "50") int limit) {
        if (offset < 0 || offset > 10_000 || limit < 1 || limit > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "offset must be 0..10000 and limit must be 1..100");
        }
        return identityUserDirectoryService.searchForAdmin(
                jwt.getIssuer().toString(), jwt.getSubject(), userId, status, offset, limit);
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

    @GetMapping("/internal/v1/principals/by-party/{partyId}")
    @PreAuthorize("hasAuthority('identity-party-resolver')")
    public PrivateIdentityPrincipalResponse partyPrincipalReference(@PathVariable UUID partyId) {
        return identityPrincipalService.resolvePartyReference(partyId);
    }

    @PostMapping("/internal/v1/identity/users/{userId}/disable")
    @PreAuthorize("hasAuthority('identity-user-lifecycle-manager')")
    public com.banking.platform.identity.domain.IdentityMapping disableUser(
            @PathVariable UUID userId,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        return identityPrincipalService.changeStatus(
                userId, IdentityStatus.DISABLED,
                jwt.getSubject(), correlationId(request));
    }

    @PostMapping("/internal/v1/identity/users/{userId}/lock")
    @PreAuthorize("hasAuthority('identity-user-lifecycle-manager')")
    public com.banking.platform.identity.domain.IdentityMapping lockUser(
            @PathVariable UUID userId,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        return identityPrincipalService.changeStatus(
                userId, IdentityStatus.LOCKED,
                jwt.getSubject(), correlationId(request));
    }

    @PostMapping("/internal/v1/identity/users/{userId}/unlock")
    @PreAuthorize("hasAuthority('identity-user-lifecycle-manager')")
    public com.banking.platform.identity.domain.IdentityMapping unlockUser(
            @PathVariable UUID userId,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        return identityPrincipalService.changeStatus(
                userId, IdentityStatus.ACTIVE,
                jwt.getSubject(), correlationId(request));
    }

    private String correlationId(HttpServletRequest request) {
        String value = request.getHeader("X-Correlation-Id");
        if (value == null || value.isBlank()) value = request.getHeader("X-Correlation-ID");
        return value == null || value.isBlank() || value.length() > 128
                ? UUID.randomUUID().toString() : value.trim();
    }

    public record PrincipalResolveRequest(String issuer, String subject) {}
}
