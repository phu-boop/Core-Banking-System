package com.banking.platform.account.integration;

import java.util.Optional;
import java.util.UUID;

public interface BranchReferenceClient {
    Optional<BranchReference> findById(UUID branchId, String correlationId);

    class BranchServiceUnavailableException extends RuntimeException {
        public BranchServiceUnavailableException(Throwable cause) {
            super("Branch Service could not validate the reference", cause);
        }

        public BranchServiceUnavailableException(String message) {
            super(message);
        }
    }
}
