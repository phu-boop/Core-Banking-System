package com.banking.platform.branch.domain;

import java.util.UUID;

/** Minimal branch reference for service-to-service validation. */
public record BranchReferenceResponse(UUID branchId, BranchStatus status) {}
