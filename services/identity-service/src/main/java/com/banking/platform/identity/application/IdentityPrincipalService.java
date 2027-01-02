package com.banking.platform.identity.application;

import com.banking.platform.identity.domain.IdentityPrincipalResponse;
import com.banking.platform.identity.domain.PrivateIdentityPrincipalResponse;
import com.banking.platform.identity.domain.IdentityMapping;
import com.banking.platform.identity.domain.IdentityStatus;
import com.banking.platform.identity.application.port.out.IdentityMappingRepository;
import org.slf4j.MDC;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdentityPrincipalService {

    private final IdentityMappingRepository identityMappingRepository;

    public IdentityPrincipalService(IdentityMappingRepository identityMappingRepository) {
        this.identityMappingRepository = identityMappingRepository;
    }
    
    @Transactional(noRollbackFor = AccessDeniedException.class)
    public IdentityPrincipalResponse resolve(String issuer, String subject) {
        String resourceId = IdentityPrincipalReference.opaque(issuer, subject);
        String correlationId = MDC.get("correlationId");
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }

        var mapping = identityMappingRepository.findByIssuerAndSubject(issuer, subject);
        if (mapping.isEmpty() || mapping.get().status() != IdentityStatus.ACTIVE) {
            identityMappingRepository.recordResolutionAudit(
                    "UNKNOWN",
                    "IDENTITY_PRINCIPAL_RESOLVE",
                    resourceId,
                    "DENIED",
                    correlationId);
            throw new IdentityNotProvisionedException("Identity mapping is not active");
        }

        IdentityMapping active = mapping.get();
        identityMappingRepository.recordResolutionAudit(
                active.userId().toString(),
                "IDENTITY_PRINCIPAL_RESOLVE",
                resourceId,
                "SUCCESS",
                correlationId);
        return new IdentityPrincipalResponse(
                active.userId(),
                active.partyId(),
                identityMappingRepository.findGrantsByUserId(active.userId()));
    }

    @Transactional(readOnly = true)
    public PrivateIdentityPrincipalResponse resolveReference(String issuer, String subject) {
        var mapping = identityMappingRepository.findByIssuerAndSubject(issuer, subject);
        if (mapping.isEmpty() || mapping.get().status() != IdentityStatus.ACTIVE) {
            throw new IdentityNotProvisionedException("Identity mapping is not active");
        }
        return new PrivateIdentityPrincipalResponse(
                mapping.get().userId(),
                "ACTIVE");
    }

    @Transactional(readOnly = true)
    public PrivateIdentityPrincipalResponse resolveReference(UUID userId) {
        var mapping = identityMappingRepository.findByUserId(userId);
        if (mapping.isEmpty() || mapping.get().status() != IdentityStatus.ACTIVE) {
            throw new IdentityNotProvisionedException("Identity mapping is not active");
        }
        return new PrivateIdentityPrincipalResponse(
                mapping.get().userId(),
                "ACTIVE");
    }

    @Transactional(readOnly = true)
    public PrivateIdentityPrincipalResponse resolvePartyReference(UUID partyId) {
        var mapping = identityMappingRepository.findByPartyId(partyId);
        if (mapping.isEmpty() || mapping.get().status() != IdentityStatus.ACTIVE) {
            throw new IdentityNotProvisionedException("Identity mapping is not active");
        }
        return new PrivateIdentityPrincipalResponse(
                mapping.get().userId(),
                "ACTIVE");
    }

    @Transactional
    public IdentityMapping changeStatus(
            UUID userId,
            IdentityStatus status,
            String actor,
            String correlationId) {
        if (userId == null || status == null) {
            throw new IllegalArgumentException("userId and status are required");
        }
        IdentityMapping mapping = identityMappingRepository.updateStatus(userId, status)
                .orElseThrow(() -> new IdentityNotProvisionedException("Identity mapping was not found"));
        identityMappingRepository.recordResolutionAudit(
                actor == null || actor.isBlank() ? "UNKNOWN" : actor,
                "IDENTITY_USER_STATUS_" + status.name(),
                userId.toString(),
                "SUCCESS",
                correlationId == null || correlationId.isBlank()
                        ? UUID.randomUUID().toString() : correlationId);
        return mapping;
    }
}
