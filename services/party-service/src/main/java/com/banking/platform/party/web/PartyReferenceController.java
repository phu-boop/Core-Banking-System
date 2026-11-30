package com.banking.platform.party.web;

import com.banking.platform.party.application.PartyService;
import com.banking.platform.party.domain.PartyReferenceResponse;
import com.banking.platform.party.domain.PartyResponse;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PartyReferenceController {
    private final PartyService partyService;

    public PartyReferenceController(PartyService partyService) {
        this.partyService = partyService;
    }

    @GetMapping("/internal/v1/parties/{partyId}/reference")
    @PreAuthorize("hasAuthority('party-reference-reader')")
    public PartyReferenceResponse reference(@PathVariable UUID partyId) {
        PartyResponse party = partyService.get(partyId);
        return new PartyReferenceResponse(
                party.partyId(),
                party.partyType(),
                party.status());
    }
}
