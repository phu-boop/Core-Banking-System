package com.banking.platform.party.application;

import com.banking.platform.party.domain.PartyType;
import java.time.LocalDate;
import java.util.UUID;

public record CreatePartyCommand(
        PartyType partyType,
        String displayName,
        UUID managingBranchId,
        IndividualProfile individualProfile) {

    public record IndividualProfile(
            String firstName,
            String lastName,
            LocalDate dateOfBirth,
            String nationalIdHash) {}
}
