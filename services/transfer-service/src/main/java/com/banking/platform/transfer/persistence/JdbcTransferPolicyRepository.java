package com.banking.platform.transfer.persistence;

import com.banking.platform.transfer.application.TransferPolicyService.TransferLimitPolicy;
import com.banking.platform.transfer.application.TransferPolicyService.TransferPolicyAuditEntry;
import com.banking.platform.transfer.application.port.out.TransferPolicyRepository;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcTransferPolicyRepository implements TransferPolicyRepository {
    private final JdbcTemplate jdbc;

    public JdbcTransferPolicyRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<TransferLimitPolicy> findAll() {
        return jdbc.query("""
                SELECT operation_type, currency, max_per_txn_amount, max_daily_amount,
                       fee_mode, fee_value, min_fee_amount, max_fee_amount,
                       updated_by, updated_at
                FROM transfer_schema.transfer_limit_policy
                ORDER BY operation_type ASC
                """, (rs, rowNum) -> new TransferLimitPolicy(
                rs.getString("operation_type"),
                rs.getString("currency"),
                rs.getBigDecimal("max_per_txn_amount"),
                rs.getBigDecimal("max_daily_amount"),
                rs.getString("fee_mode"),
                rs.getBigDecimal("fee_value"),
                rs.getBigDecimal("min_fee_amount"),
                rs.getBigDecimal("max_fee_amount"),
                rs.getString("updated_by"),
                rs.getTimestamp("updated_at").toInstant()));
    }

    @Override
    public Optional<TransferLimitPolicy> findByOperationType(String operationType) {
        return jdbc.query("""
                SELECT operation_type, currency, max_per_txn_amount, max_daily_amount,
                       fee_mode, fee_value, min_fee_amount, max_fee_amount,
                       updated_by, updated_at
                FROM transfer_schema.transfer_limit_policy
                WHERE operation_type = ?
                """, (rs, rowNum) -> new TransferLimitPolicy(
                rs.getString("operation_type"),
                rs.getString("currency"),
                rs.getBigDecimal("max_per_txn_amount"),
                rs.getBigDecimal("max_daily_amount"),
                rs.getString("fee_mode"),
                rs.getBigDecimal("fee_value"),
                rs.getBigDecimal("min_fee_amount"),
                rs.getBigDecimal("max_fee_amount"),
                rs.getString("updated_by"),
                rs.getTimestamp("updated_at").toInstant()), operationType).stream().findFirst();
    }

    @Override
    public int updatePolicy(
            String operationType,
            BigDecimal maxPerTxnAmount,
            BigDecimal maxDailyAmount,
            String feeMode,
            BigDecimal feeValue,
            BigDecimal minFeeAmount,
            BigDecimal maxFeeAmount,
            String updatedBy,
            Instant updatedAt) {
        return jdbc.update("""
                UPDATE transfer_schema.transfer_limit_policy
                SET max_per_txn_amount = ?,
                    max_daily_amount = ?,
                    fee_mode = ?,
                    fee_value = ?,
                    min_fee_amount = ?,
                    max_fee_amount = ?,
                    updated_by = ?,
                    updated_at = ?
                WHERE operation_type = ?
                """,
                maxPerTxnAmount,
                maxDailyAmount,
                feeMode,
                feeValue,
                minFeeAmount,
                maxFeeAmount,
                updatedBy,
                Timestamp.from(updatedAt),
                operationType);
    }

    @Override
    public BigDecimal sumRetailUsageSince(UUID sourceAccountId, Instant since) {
        BigDecimal total = jdbc.queryForObject("""
                SELECT COALESCE(SUM(amount), 0)
                FROM transfer_schema.retail_transfer
                WHERE source_account_id = ?
                  AND status IN ('ACCEPTED', 'PROCESSING', 'UNKNOWN', 'SETTLED')
                  AND created_at >= ?
                """, BigDecimal.class, sourceAccountId, Timestamp.from(since));
        return total == null ? BigDecimal.ZERO : total;
    }

    @Override
    public BigDecimal sumCorporateUsageSince(UUID organizationId, String operationType, Instant since) {
        BigDecimal total = jdbc.queryForObject("""
                SELECT COALESCE(SUM(amount), 0)
                FROM transfer_schema.transfers
                WHERE organization_id = ?
                  AND operation_type = ?
                  AND currency = 'VND'
                  AND status NOT IN ('REJECTED', 'CANCELLED', 'INTERBANK_FAILED')
                  AND created_at >= ?
                """, BigDecimal.class, organizationId, operationType, Timestamp.from(since));
        return total == null ? BigDecimal.ZERO : total;
    }

    @Override
    public void recordAudit(TransferLimitPolicy before, TransferLimitPolicy after, String actorSubject) {
        jdbc.update("""
                INSERT INTO transfer_schema.transfer_limit_policy_audit (
                    audit_id, operation_type,
                    before_max_per_txn_amount, before_max_daily_amount, before_fee_mode, before_fee_value,
                    after_max_per_txn_amount, after_max_daily_amount, after_fee_mode, after_fee_value,
                    actor_subject, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                after.operationType(),
                before.maxPerTxnAmount(),
                before.maxDailyAmount(),
                before.feeMode(),
                before.feeValue(),
                after.maxPerTxnAmount(),
                after.maxDailyAmount(),
                after.feeMode(),
                after.feeValue(),
                actorSubject,
                Timestamp.from(Instant.now()));
    }

    @Override
    public List<TransferPolicyAuditEntry> listAudit(String operationType, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        if (operationType != null && !operationType.isBlank()) {
            return jdbc.query("""
                    SELECT audit_id, operation_type,
                           before_max_per_txn_amount, before_max_daily_amount, before_fee_mode, before_fee_value,
                           after_max_per_txn_amount, after_max_daily_amount, after_fee_mode, after_fee_value,
                           actor_subject, created_at
                    FROM transfer_schema.transfer_limit_policy_audit
                    WHERE operation_type = ?
                    ORDER BY created_at DESC
                    LIMIT ?
                    """, (rs, rowNum) -> new TransferPolicyAuditEntry(
                    rs.getObject("audit_id", UUID.class),
                    rs.getString("operation_type"),
                    rs.getBigDecimal("before_max_per_txn_amount"),
                    rs.getBigDecimal("before_max_daily_amount"),
                    rs.getString("before_fee_mode"),
                    rs.getBigDecimal("before_fee_value"),
                    rs.getBigDecimal("after_max_per_txn_amount"),
                    rs.getBigDecimal("after_max_daily_amount"),
                    rs.getString("after_fee_mode"),
                    rs.getBigDecimal("after_fee_value"),
                    rs.getString("actor_subject"),
                    rs.getTimestamp("created_at").toInstant()), operationType.trim().toUpperCase(), safeLimit);
        }
        return jdbc.query("""
                SELECT audit_id, operation_type,
                       before_max_per_txn_amount, before_max_daily_amount, before_fee_mode, before_fee_value,
                       after_max_per_txn_amount, after_max_daily_amount, after_fee_mode, after_fee_value,
                       actor_subject, created_at
                FROM transfer_schema.transfer_limit_policy_audit
                ORDER BY created_at DESC
                LIMIT ?
                """, (rs, rowNum) -> new TransferPolicyAuditEntry(
                rs.getObject("audit_id", UUID.class),
                rs.getString("operation_type"),
                rs.getBigDecimal("before_max_per_txn_amount"),
                rs.getBigDecimal("before_max_daily_amount"),
                rs.getString("before_fee_mode"),
                rs.getBigDecimal("before_fee_value"),
                rs.getBigDecimal("after_max_per_txn_amount"),
                rs.getBigDecimal("after_max_daily_amount"),
                rs.getString("after_fee_mode"),
                rs.getBigDecimal("after_fee_value"),
                rs.getString("actor_subject"),
                rs.getTimestamp("created_at").toInstant()), safeLimit);
    }
}
