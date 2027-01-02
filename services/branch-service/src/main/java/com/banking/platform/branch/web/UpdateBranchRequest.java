package com.banking.platform.branch.web;

import com.banking.platform.branch.domain.BranchStatus;

public record UpdateBranchRequest(String name, BranchStatus status) {
}
