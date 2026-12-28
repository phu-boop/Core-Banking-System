package com.banking.platform.party.web;

import com.banking.platform.party.application.PartyService;
import com.banking.platform.party.domain.PartyResponse;
import com.banking.platform.party.domain.PartyType;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/v1/parties/retail-seeds")
public class RetailSeedPartyController {
    private static final String RETAIL_SEED_CODE = "DEMO-CUST-001";
    private final PartyService partyService;

    public RetailSeedPartyController(PartyService partyService) {
        this.partyService = partyService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('party-customer-seed-create')")
    public ResponseEntity<PartyResponse> create(
            @RequestBody RetailSeedPartyRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = "X-Correlation-ID", defaultValue = "none") String correlationId,
            @AuthenticationPrincipal Jwt jwt) {
        if (request == null || !RETAIL_SEED_CODE.equals(request.seedCode())) {
            throw new PartyService.InvalidPartyException("Only the approved Retail seed code is accepted");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key is required");
        }
        CreatePartyRequest party = new CreatePartyRequest(
                PartyType.INDIVIDUAL,
                "Demo Customer 01",
                null,
                new CreatePartyRequest.IndividualProfileRequest(
                        "Demo", "Customer 01", null, null));
        return ResponseEntity.status(HttpStatus.CREATED).body(
                partyService.create(party, actor(jwt), idempotencyKey, correlationId));
    }

    private String actor(Jwt jwt) {
        return jwt.getIssuer() + "/" + jwt.getSubject();
    }

    public record RetailSeedPartyRequest(String seedCode) {}
}
