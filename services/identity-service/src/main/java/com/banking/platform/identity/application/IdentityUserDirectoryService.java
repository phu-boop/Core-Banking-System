package com.banking.platform.identity.application;

import com.banking.platform.identity.domain.IdentityMapping;
import com.banking.platform.identity.domain.IdentityRoleAssignmentSummary;
import com.banking.platform.identity.domain.IdentityStatus;
import com.banking.platform.identity.domain.IdentityUserDirectoryEntry;
import com.banking.platform.identity.domain.IdentityUserDirectoryResponse;
import com.banking.platform.identity.application.port.out.IdentityMappingRepository;
import com.banking.platform.identity.application.port.out.IdentityUserDirectoryRepository;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdentityUserDirectoryService {

    private final IdentityMappingRepository identityMappingRepository;
    private final IdentityUserDirectoryRepository identityUserDirectoryRepository;

    public IdentityUserDirectoryService(
            IdentityMappingRepository identityMappingRepository,
            IdentityUserDirectoryRepository identityUserDirectoryRepository) {
        this.identityMappingRepository = identityMappingRepository;
        this.identityUserDirectoryRepository = identityUserDirectoryRepository;
    }

    @Transactional(readOnly = true)
    public IdentityUserDirectoryResponse search(
            String issuer, String subject, UUID targetUserId, int offset, int limit) {
        IdentityMapping operator = identityMappingRepository.findByIssuerAndSubject(issuer, subject)
                .filter(mapping -> mapping.status() == IdentityStatus.ACTIVE)
                .orElseThrow(() -> new AccessDeniedException("Identity mapping is not active"));
        if (!identityUserDirectoryRepository.hasActivePartyAccess(operator.userId())) {
            throw new AccessDeniedException("No Party-scoped user directory access is assigned");
        }

        List<IdentityMapping> mappings = identityUserDirectoryRepository.findUsers(
                operator.userId(), targetUserId, offset, limit);
        var assignments = identityUserDirectoryRepository.findAssignments(
                mappings.stream().map(IdentityMapping::userId).toList());
        List<IdentityUserDirectoryEntry> users = mappings.stream()
                .map(mapping -> new IdentityUserDirectoryEntry(
                        mapping.userId(),
                        mapping.status(),
                        mapping.partyId(),
                        assignments.getOrDefault(mapping.userId(), List.of())))
                .collect(Collectors.toList());
        return new IdentityUserDirectoryResponse(
                users,
                identityUserDirectoryRepository.countUsers(operator.userId(), targetUserId),
                offset,
                limit);
    }

    @Transactional(readOnly = true)
    public IdentityUserDirectoryResponse searchForAdmin(
            String issuer,
            String subject,
            UUID targetUserId,
            IdentityStatus status,
            int offset,
            int limit) {
        identityMappingRepository.findByIssuerAndSubject(issuer, subject)
                .filter(mapping -> mapping.status() == IdentityStatus.ACTIVE)
                .orElseThrow(() -> new AccessDeniedException("Identity mapping is not active"));

        List<IdentityMapping> mappings = identityUserDirectoryRepository.findAllForAdmin(
                targetUserId, status, offset, limit);
        var assignments = identityUserDirectoryRepository.findAssignments(
                mappings.stream().map(IdentityMapping::userId).toList());
        List<IdentityUserDirectoryEntry> users = mappings.stream()
                .map(mapping -> new IdentityUserDirectoryEntry(
                        mapping.userId(),
                        mapping.status(),
                        mapping.partyId(),
                        assignments.getOrDefault(mapping.userId(), List.of())))
                .collect(Collectors.toList());
        return new IdentityUserDirectoryResponse(
                users,
                identityUserDirectoryRepository.countAllForAdmin(targetUserId, status),
                offset,
                limit);
    }
}
