package com.banking.platform.transfer.application.port.out;

import com.banking.platform.transfer.application.TransferPolicyService.TransferLimitPolicy;
import com.banking.platform.transfer.application.TransferPolicyService.TransferPolicyAuditEntry;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransferPolicyRepository {
    List<TransferLimitPolicy> findAll();

    Optional<TransferLimitPolicy> findByOperationType(String operationType);

    int updatePolicy(
            String operationType,
            BigDecimal maxPerTxnAmount,
            BigDecimal maxDailyAmount,
            String feeMode,
            BigDecimal feeValue,
            BigDecimal minFeeAmount,
            BigDecimal maxFeeAmount,
            String updatedBy,
            Instant updatedAt);

    BigDecimal sumRetailUsageSince(UUID sourceAccountId, Instant since);

    BigDecimal sumCorporateUsageSince(UUID organizationId, String operationType, Instant since);

    default void recordAudit(TransferLimitPolicy before, TransferLimitPolicy after, String actorSubject) {}

    default List<TransferPolicyAuditEntry> listAudit(String operationType, int limit) {
        return List.of();
    }
}
