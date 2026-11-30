package com.banking.platform.party.domain;

import java.util.UUID;

public record PartyReferenceResponse(
        UUID partyId,
        PartyType partyType,
        PartyStatus status) {}
