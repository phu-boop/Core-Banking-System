package com.banking.platform.branch.application.port.out;

import com.banking.platform.branch.domain.BranchPage;
import com.banking.platform.branch.domain.BranchResponse;
import com.banking.platform.branch.domain.BranchStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BranchRepository {
    BranchResponse create(UUID branchId, String code, String name);

    Optional<BranchResponse> findById(UUID branchId);

    BranchPage findPage(BranchStatus status, int page, int size,
                        boolean allBranches, List<UUID> branchIds);

    void recordCreateAudit(String actor, UUID branchId, String correlationId);

    Optional<BranchResponse> update(UUID branchId, String name, BranchStatus status);

    void recordUpdateAudit(String actor, UUID branchId, String correlationId);
}
