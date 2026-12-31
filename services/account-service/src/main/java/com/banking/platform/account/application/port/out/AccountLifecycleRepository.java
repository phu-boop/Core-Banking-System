package com.banking.platform.account.application.port.out;

import com.banking.platform.account.domain.AccountLifecycleRequestRecord;
import com.banking.platform.account.domain.AccountOpeningDecisionType;
import com.banking.platform.account.domain.AccountOpeningStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountLifecycleRepository {
    record IdempotencyRecord(String payloadHash, String responseBody) {}

    AccountLifecycleRequestRecord insertRequest(AccountLifecycleRequestRecord record);

    Optional<AccountLifecycleRequestRecord> findById(UUID requestId);

    Optional<AccountLifecycleRequestRecord> lockForDecision(UUID requestId);

    List<AccountLifecycleRequestRecord> listByBranch(
            UUID branchId, AccountOpeningStatus status, int offset, int limit);

    long countByBranch(UUID branchId, AccountOpeningStatus status);

    int markCompleted(
            UUID requestId, UUID decidedByUserId, String decidedByActor, String reason);

    int markRejected(
            UUID requestId, UUID decidedByUserId, String decidedByActor, String reason);

    int insertIdempotencyReservation(
            String actor, String operation, String idempotencyKey, String payloadHash);

    Optional<IdempotencyRecord> findIdempotency(
            String actor, String operation, String idempotencyKey);

    void completeIdempotency(
            String actor, String operation, String idempotencyKey, String responseBody);

    void appendAudit(
            UUID requestId, UUID accountId, UUID partyId, UUID branchId,
            String actor, UUID actorUserId, String action, String result, String correlationId);
}
