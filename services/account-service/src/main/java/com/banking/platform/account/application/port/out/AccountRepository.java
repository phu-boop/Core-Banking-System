package com.banking.platform.account.application.port.out;

import com.banking.platform.account.domain.AccountResponse;
import com.banking.platform.account.domain.AccountStatus;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepository {
    AccountResponse create(UUID accountId, String accountNumber, UUID partyId);

    void recordCreated(UUID accountId, UUID partyId, String actor, String correlationId);

    Optional<AccountResponse> findById(UUID accountId);

    List<AccountResponse> findByPartyId(UUID partyId);

    List<StaffAccountRow> searchForStaff(
            UUID branchId,
            UUID partyId,
            AccountStatus status,
            String query,
            int offset,
            int limit);

    long countForStaff(
            UUID branchId,
            UUID partyId,
            AccountStatus status,
            String query);

    boolean transition(UUID accountId, AccountStatus fromStatus, AccountStatus toStatus,
                       String reason, String actor, String correlationId);

    record StaffAccountRow(
            UUID accountId,
            String accountNumber,
            UUID partyId,
            String accountType,
            AccountStatus status,
            String currency,
            UUID branchId,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }
}
