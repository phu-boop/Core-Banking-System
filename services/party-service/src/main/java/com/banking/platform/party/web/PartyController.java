package com.banking.platform.party.web;

import com.banking.platform.party.application.PartyService;
import com.banking.platform.party.application.PartyAuthorizationService;
import com.banking.platform.party.domain.PartyLookupResponse;
import com.banking.platform.party.domain.PartyResponse;
import com.banking.platform.party.domain.PartyStatus;
import com.banking.platform.party.domain.PartyType;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/customers")
public class PartyController {
    private final PartyService partyService;
    private final PartyAuthorizationService partyAuthorization;

    public PartyController(
            PartyService partyService, PartyAuthorizationService partyAuthorization) {
        this.partyService = partyService;
        this.partyAuthorization = partyAuthorization;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('party:create')")
    public ResponseEntity<?> create(
            @RequestBody CreatePartyRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest servletRequest) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key is required");
        }
        String correlationId = correlationId(servletRequest);
        PartyResponse response = partyService.create(request, actor(jwt),
                idempotencyKey, correlationId);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public PartyLookupResponse lookup(
            @RequestParam UUID branchId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) PartyType partyType,
            @RequestParam(required = false) PartyStatus status,
            @RequestParam(defaultValue = "20") int limit,
            @AuthenticationPrincipal Jwt jwt) {
        partyAuthorization.requireBranchLookup(jwt.getTokenValue(), branchId);
        return partyService.lookupByBranch(branchId, q, partyType, status, limit);
    }

    @GetMapping("/duplicates")
    public PartyLookupResponse duplicates(
            @RequestParam UUID branchId,
            @RequestParam String displayName,
            @RequestParam PartyType partyType,
            @RequestParam(required = false) String nationalIdHash,
            @AuthenticationPrincipal Jwt jwt) {
        partyAuthorization.requireBranchLookup(jwt.getTokenValue(), branchId);
        return partyService.findDuplicates(branchId, displayName, partyType, nationalIdHash);
    }

    @GetMapping("/{partyId}")
    public PartyResponse get(
            @PathVariable UUID partyId, @AuthenticationPrincipal Jwt jwt) {
        partyAuthorization.requireResourceScope(jwt.getTokenValue(), "party:read", partyId);
        return partyService.get(partyId);
    }

    @PatchMapping("/{partyId}")
    public PartyResponse update(@PathVariable UUID partyId,
                                @RequestBody UpdatePartyRequest request,
                                @AuthenticationPrincipal Jwt jwt,
                                HttpServletRequest servletRequest) {
        partyAuthorization.requireResourceScope(jwt.getTokenValue(), "party:update", partyId);
        return partyService.update(partyId, request, actor(jwt),
                correlationId(servletRequest));
    }

    private String actor(Jwt jwt) {
        return jwt.getIssuer() + "/" + jwt.getSubject();
    }

    private String correlationId(HttpServletRequest request) {
        String value = request.getHeader("X-Correlation-ID");
        return value == null || value.isBlank() ? UUID.randomUUID().toString() : value;
    }
}
