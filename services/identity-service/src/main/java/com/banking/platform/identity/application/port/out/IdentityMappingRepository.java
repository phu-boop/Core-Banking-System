package com.banking.platform.identity.application.port.out;

import com.banking.platform.identity.domain.IdentityMapping;
import com.banking.platform.identity.domain.IdentityStatus;
import com.banking.platform.identity.domain.ScopedGrant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IdentityMappingRepository {

    Optional<IdentityMapping> findByIssuerAndSubject(String issuer, String subject);

    Optional<IdentityMapping> findByUserId(UUID userId);

    Optional<IdentityMapping> findByPartyId(UUID partyId);

    List<ScopedGrant> findGrantsByUserId(UUID userId);

    void recordResolutionAudit(
            String actor,
            String action,
            String resourceId,
            String result,
            String correlationId);

    Optional<IdentityMapping> updateStatus(UUID userId, IdentityStatus status);
}
