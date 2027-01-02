package com.banking.platform.party.application.port.out;

import com.banking.platform.party.application.CreatePartyCommand;
import com.banking.platform.party.application.UpdatePartyCommand;
import com.banking.platform.party.domain.PartyResponse;
import com.banking.platform.party.domain.PartyStatus;
import com.banking.platform.party.domain.PartySummaryResponse;
import com.banking.platform.party.domain.PartyType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PartyRepository {
    PartyResponse create(UUID partyId, CreatePartyCommand command);

    Optional<PartyResponse> findById(UUID partyId);

    List<PartySummaryResponse> searchByBranch(
            UUID branchId, String query, PartyType partyType, PartyStatus status, int limit);

    long countByBranch(
            UUID branchId, String query, PartyType partyType, PartyStatus status);

    List<PartySummaryResponse> findDuplicateCandidates(
            UUID branchId, String displayName, PartyType partyType, String nationalIdHash);

    int update(UUID partyId, UpdatePartyCommand command);

    void recordAudit(
            String actor,
            String action,
            String resourceId,
            String result,
            String correlationId,
            UUID partyId,
            UUID branchId);
}
