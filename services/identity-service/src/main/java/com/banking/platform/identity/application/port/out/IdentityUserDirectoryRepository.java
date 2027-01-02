package com.banking.platform.identity.application.port.out;

import com.banking.platform.identity.domain.IdentityMapping;
import com.banking.platform.identity.domain.IdentityRoleAssignmentSummary;
import com.banking.platform.identity.domain.IdentityStatus;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface IdentityUserDirectoryRepository {

    boolean hasActivePartyAccess(UUID operatorUserId);

    List<IdentityMapping> findUsers(
            UUID operatorUserId, UUID targetUserId, int offset, int limit);

    long countUsers(UUID operatorUserId, UUID targetUserId);

    List<IdentityMapping> findAllForAdmin(
            UUID targetUserId, IdentityStatus status, int offset, int limit);

    long countAllForAdmin(UUID targetUserId, IdentityStatus status);

    Map<UUID, List<IdentityRoleAssignmentSummary>> findAssignments(List<UUID> userIds);
}
