package com.banking.platform.identity.application.port.out;

import com.banking.platform.identity.domain.IdentityMapping;
import com.banking.platform.identity.domain.IdentityRoleAssignmentSummary;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface IdentityUserDirectoryRepository {

    boolean hasActivePartyAccess(UUID operatorUserId);

    List<IdentityMapping> findUsers(
            UUID operatorUserId, UUID targetUserId, int offset, int limit);

    long countUsers(UUID operatorUserId, UUID targetUserId);

    Map<UUID, List<IdentityRoleAssignmentSummary>> findAssignments(List<UUID> userIds);
}
