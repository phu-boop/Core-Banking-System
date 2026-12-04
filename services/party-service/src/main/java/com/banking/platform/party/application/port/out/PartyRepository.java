package com.banking.platform.party.application.port.out;

import com.banking.platform.party.application.CreatePartyCommand;
import com.banking.platform.party.application.UpdatePartyCommand;
import com.banking.platform.party.domain.PartyResponse;
import java.util.Optional;
import java.util.UUID;

public interface PartyRepository {
    PartyResponse create(UUID partyId, CreatePartyCommand command);

    Optional<PartyResponse> findById(UUID partyId);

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
