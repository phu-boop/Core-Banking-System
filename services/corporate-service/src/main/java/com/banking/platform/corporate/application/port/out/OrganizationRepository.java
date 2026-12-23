package com.banking.platform.corporate.application.port.out;

import com.banking.platform.corporate.domain.OrganizationResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrganizationRepository {
    OrganizationResponse create(UUID organizationId, UUID partyId,
                                String actor, String correlationId);

    Optional<OrganizationResponse> findById(UUID organizationId);

    List<OrganizationResponse> findActiveForUser(UUID userId);
}
