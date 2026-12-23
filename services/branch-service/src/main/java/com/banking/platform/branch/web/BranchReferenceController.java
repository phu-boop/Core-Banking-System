package com.banking.platform.branch.web;

import com.banking.platform.branch.application.BranchService;
import com.banking.platform.branch.domain.BranchReferenceResponse;
import com.banking.platform.branch.domain.BranchResponse;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service Branch reference endpoint for other trusted workloads
 * (for example identity-provisioner validating a branch before creating a request).
 */
@RestController
public class BranchReferenceController {
    private final BranchService branchService;

    public BranchReferenceController(BranchService branchService) {
        this.branchService = branchService;
    }

    @GetMapping("/internal/v1/branches/{branchId}/reference")
    @PreAuthorize("hasAuthority('branch-reference-reader')")
    public BranchReferenceResponse reference(@PathVariable UUID branchId) {
        BranchResponse branch = branchService.getReference(branchId);
        return new BranchReferenceResponse(branch.branchId(), branch.status());
    }
}
