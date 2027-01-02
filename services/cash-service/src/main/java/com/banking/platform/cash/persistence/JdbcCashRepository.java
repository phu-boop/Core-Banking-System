package com.banking.platform.cash.persistence;

import com.banking.platform.cash.application.port.out.CashRepository;
import com.banking.platform.cash.domain.CashModels.CashDrawer;
import com.banking.platform.cash.domain.CashModels.CashPageResponse;
import com.banking.platform.cash.domain.CashModels.CashReceiptRecord;
import com.banking.platform.cash.domain.CashModels.CashTransactionRecord;
import com.banking.platform.cash.domain.CashTransactionStatus;
import com.banking.platform.cash.domain.CashTransactionType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcCashRepository implements CashRepository {
    private final JdbcTemplate jdbc;

    public JdbcCashRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<CashDrawer> findOpenDrawerByBranch(UUID branchId) {
        List<CashDrawer> rows = jdbc.query(
                "SELECT drawer_id, branch_id, gl_account_id, currency, status "
                        + "FROM cash_schema.cash_drawers WHERE branch_id = ? AND status = 'OPEN'",
                (rs, rowNum) -> new CashDrawer(
                        rs.getObject("drawer_id", UUID.class),
                        rs.getObject("branch_id", UUID.class),
                        rs.getObject("gl_account_id", UUID.class),
                        rs.getString("currency"),
                        rs.getString("status")),
                branchId);
        return rows.stream().findFirst();
    }

    @Override
    public Optional<CashDrawer> findDrawerByBranch(UUID branchId) {
        List<CashDrawer> rows = jdbc.query(
                "SELECT drawer_id, branch_id, gl_account_id, currency, status "
                        + "FROM cash_schema.cash_drawers WHERE branch_id = ?",
                (rs, rowNum) -> new CashDrawer(
                        rs.getObject("drawer_id", UUID.class),
                        rs.getObject("branch_id", UUID.class),
                        rs.getObject("gl_account_id", UUID.class),
                        rs.getString("currency"),
                        rs.getString("status")),
                branchId);
        return rows.stream().findFirst();
    }

    @Override
    public CashDrawer upsertDrawerOpen(UUID drawerId, UUID branchId, UUID glAccountId, String currency) {
        List<CashDrawer> rows = jdbc.query("""
                INSERT INTO cash_schema.cash_drawers
                    (drawer_id, branch_id, gl_account_id, currency, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'OPEN', now(), now())
                ON CONFLICT (branch_id) DO UPDATE
                    SET gl_account_id = EXCLUDED.gl_account_id,
                        currency = EXCLUDED.currency,
                        status = 'OPEN',
                        updated_at = now()
                RETURNING drawer_id, branch_id, gl_account_id, currency, status
                """,
                (rs, rowNum) -> new CashDrawer(
                        rs.getObject("drawer_id", UUID.class),
                        rs.getObject("branch_id", UUID.class),
                        rs.getObject("gl_account_id", UUID.class),
                        rs.getString("currency"),
                        rs.getString("status")),
                drawerId, branchId, glAccountId, currency);
        return rows.getFirst();
    }

    @Override
    public Optional<CashDrawer> updateDrawerStatus(UUID branchId, String status) {
        List<CashDrawer> rows = jdbc.query("""
                UPDATE cash_schema.cash_drawers
                SET status = ?, updated_at = now()
                WHERE branch_id = ?
                RETURNING drawer_id, branch_id, gl_account_id, currency, status
                """,
                (rs, rowNum) -> new CashDrawer(
                        rs.getObject("drawer_id", UUID.class),
                        rs.getObject("branch_id", UUID.class),
                        rs.getObject("gl_account_id", UUID.class),
                        rs.getString("currency"),
                        rs.getString("status")),
                status, branchId);
        return rows.stream().findFirst();
    }

    @Override
    public DrawerDailySummary summarizeBranchToday(UUID branchId) {
        return jdbc.queryForObject("""
                SELECT
                    COALESCE(SUM(CASE WHEN type = 'DEPOSIT' AND status = 'POSTED' AND created_at >= date_trunc('day', now()) THEN amount ELSE 0 END), 0) AS deposit_total,
                    COALESCE(SUM(CASE WHEN type = 'WITHDRAWAL' AND status = 'POSTED' AND created_at >= date_trunc('day', now()) THEN amount ELSE 0 END), 0) AS withdrawal_total,
                    COUNT(*) FILTER (WHERE status = 'POSTED' AND created_at >= date_trunc('day', now())) AS posted_count,
                    COUNT(*) FILTER (WHERE status = 'PENDING_APPROVAL') AS pending_approval_count,
                    COUNT(*) FILTER (WHERE status = 'UNKNOWN') AS unknown_count
                FROM cash_schema.cash_transactions
                WHERE branch_id = ?
                """,
                (rs, rowNum) -> new DrawerDailySummary(
                        rs.getBigDecimal("deposit_total"),
                        rs.getBigDecimal("withdrawal_total"),
                        rs.getLong("posted_count"),
                        rs.getLong("pending_approval_count"),
                        rs.getLong("unknown_count")),
                branchId);
    }

    @Override
    public Optional<IdempotencyRecord> findIdempotency(
            String key, String actorSubject, UUID branchId, String operation) {
        List<IdempotencyRecord> rows = jdbc.query(
                "SELECT transaction_id, payload_hash FROM cash_schema.cash_idempotency "
                        + "WHERE idempotency_key = ? AND actor_subject = ? AND branch_id = ? AND operation = ?",
                (rs, rowNum) -> new IdempotencyRecord(
                        rs.getObject("transaction_id", UUID.class),
                        rs.getString("payload_hash")),
                key, actorSubject, branchId, operation);
        return rows.stream().findFirst();
    }

    @Override
    public void saveIdempotency(
            String key, String actorSubject, UUID branchId, String operation,
            String payloadHash, UUID transactionId) {
        jdbc.update(
                "INSERT INTO cash_schema.cash_idempotency "
                        + "(idempotency_key, actor_subject, branch_id, operation, payload_hash, transaction_id) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                key, actorSubject, branchId, operation, payloadHash, transactionId);
    }

    @Override
    public void insertTransaction(CashTransactionRecord record) {
        jdbc.update("""
                INSERT INTO cash_schema.cash_transactions (
                    transaction_id, operation_key, branch_id, drawer_id, account_id,
                    masked_account_number, type, amount, currency, status,
                    maker_user_id, checker_user_id, ledger_journal_id, reference_note,
                    rejection_reason, correlation_id, created_at, updated_at, posted_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                record.transactionId(), record.operationKey(), record.branchId(),
                record.drawerId(), record.accountId(), record.maskedAccountNumber(),
                record.type().name(), record.amount(), record.currency(),
                record.status().name(), record.makerUserId(), record.checkerUserId(),
                record.ledgerJournalId(), record.referenceNote(), record.rejectionReason(),
                record.correlationId(), Timestamp.from(record.createdAt()),
                Timestamp.from(record.updatedAt()),
                record.postedAt() != null ? Timestamp.from(record.postedAt()) : null);
    }

    @Override
    public Optional<CashTransactionRecord> findTransaction(UUID transactionId) {
        List<CashTransactionRecord> rows = jdbc.query("""
                SELECT t.*, r.receipt_id
                FROM cash_schema.cash_transactions t
                LEFT JOIN cash_schema.cash_receipts r ON r.transaction_id = t.transaction_id
                WHERE t.transaction_id = ?
                """, this::mapTransaction, transactionId);
        return rows.stream().findFirst();
    }

    @Override
    public Optional<CashTransactionRecord> findTransactionForUpdate(UUID transactionId) {
        List<CashTransactionRecord> rows = jdbc.query("""
                SELECT t.*, r.receipt_id
                FROM cash_schema.cash_transactions t
                LEFT JOIN cash_schema.cash_receipts r ON r.transaction_id = t.transaction_id
                WHERE t.transaction_id = ?
                FOR UPDATE OF t
                """, this::mapTransaction, transactionId);
        return rows.stream().findFirst();
    }

    @Override
    public CashPageResponse findTransactions(
            UUID branchId, CashTransactionType type, CashTransactionStatus status, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE t.branch_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(branchId);
        if (type != null) {
            where.append(" AND t.type = ?");
            args.add(type.name());
        }
        if (status != null) {
            where.append(" AND t.status = ?");
            args.add(status.name());
        }
        Long total = jdbc.queryForObject(
                "SELECT COUNT(*) FROM cash_schema.cash_transactions t" + where,
                Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add(page * size);
        List<CashTransactionRecord> items = jdbc.query(
                "SELECT t.*, r.receipt_id FROM cash_schema.cash_transactions t "
                        + "LEFT JOIN cash_schema.cash_receipts r ON r.transaction_id = t.transaction_id"
                        + where + " ORDER BY t.created_at DESC LIMIT ? OFFSET ?",
                this::mapTransaction, pageArgs.toArray());
        return new CashPageResponse(items, page, size, total == null ? 0L : total);
    }

    @Override
    public void updateStatus(
            UUID transactionId, CashTransactionStatus status, UUID checkerUserId,
            UUID ledgerJournalId, String rejectionReason, Instant postedAt) {
        jdbc.update("""
                UPDATE cash_schema.cash_transactions
                SET status = ?,
                    checker_user_id = COALESCE(?, checker_user_id),
                    ledger_journal_id = COALESCE(?, ledger_journal_id),
                    rejection_reason = COALESCE(?, rejection_reason),
                    posted_at = COALESCE(?, posted_at),
                    updated_at = ?
                WHERE transaction_id = ?
                """,
                status.name(), checkerUserId, ledgerJournalId, rejectionReason,
                postedAt != null ? Timestamp.from(postedAt) : null,
                Timestamp.from(Instant.now()), transactionId);
    }

    @Override
    public void insertReceipt(CashReceiptRecord receipt) {
        jdbc.update("""
                INSERT INTO cash_schema.cash_receipts
                    (receipt_id, receipt_number, transaction_id, branch_id, reprint_count, snapshot_json, issued_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (transaction_id) DO NOTHING
                """,
                receipt.receiptId(), receipt.receiptNumber(), receipt.transactionId(),
                receipt.branchId(), receipt.reprintCount(), receipt.snapshotJson(),
                Timestamp.from(receipt.issuedAt()));
    }

    @Override
    public Optional<CashReceiptRecord> findReceipt(UUID receiptId) {
        List<CashReceiptRecord> rows = jdbc.query(
                "SELECT * FROM cash_schema.cash_receipts WHERE receipt_id = ?",
                (rs, rowNum) -> mapReceipt(rs, false), receiptId);
        return rows.stream().findFirst();
    }

    @Override
    public Optional<CashReceiptRecord> incrementReprintAndReturn(UUID receiptId) {
        List<CashReceiptRecord> rows = jdbc.query(
                "UPDATE cash_schema.cash_receipts SET reprint_count = reprint_count + 1 "
                        + "WHERE receipt_id = ? RETURNING *",
                (rs, rowNum) -> mapReceipt(rs, true), receiptId);
        return rows.stream().findFirst();
    }

    @Override
    public void audit(UUID transactionId, UUID branchId, UUID actorUserId, String action,
                      String result, String detail, String correlationId) {
        jdbc.update("""
                INSERT INTO cash_schema.cash_audit
                    (audit_id, transaction_id, branch_id, actor_user_id, action, result, detail, correlation_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(), transactionId, branchId, actorUserId, action, result, detail, correlationId);
    }

    @Override
    public List<CashAuditEntry> findAuditByTransaction(UUID transactionId, UUID branchId) {
        return jdbc.query("""
                SELECT audit_id, transaction_id, branch_id, actor_user_id, action,
                       result, detail, correlation_id, created_at
                FROM cash_schema.cash_audit
                WHERE transaction_id = ? AND branch_id = ?
                ORDER BY created_at DESC, audit_id DESC
                """,
                (rs, rowNum) -> new CashAuditEntry(
                        rs.getObject("audit_id", UUID.class),
                        rs.getObject("transaction_id", UUID.class),
                        rs.getObject("branch_id", UUID.class),
                        rs.getObject("actor_user_id", UUID.class),
                        rs.getString("action"),
                        rs.getString("result"),
                        rs.getString("detail"),
                        rs.getString("correlation_id"),
                        rs.getTimestamp("created_at").toInstant()),
                transactionId, branchId);
    }

    private CashTransactionRecord mapTransaction(ResultSet rs, int rowNum) throws SQLException {
        Timestamp posted = rs.getTimestamp("posted_at");
        return new CashTransactionRecord(
                rs.getObject("transaction_id", UUID.class),
                rs.getString("operation_key"),
                rs.getObject("branch_id", UUID.class),
                rs.getObject("drawer_id", UUID.class),
                rs.getObject("account_id", UUID.class),
                rs.getString("masked_account_number"),
                CashTransactionType.valueOf(rs.getString("type")),
                rs.getBigDecimal("amount"),
                rs.getString("currency"),
                CashTransactionStatus.valueOf(rs.getString("status")),
                rs.getObject("maker_user_id", UUID.class),
                rs.getObject("checker_user_id", UUID.class),
                rs.getObject("ledger_journal_id", UUID.class),
                rs.getString("reference_note"),
                rs.getString("rejection_reason"),
                rs.getString("correlation_id"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                posted != null ? posted.toInstant() : null,
                rs.getObject("receipt_id", UUID.class));
    }

    private CashReceiptRecord mapReceipt(ResultSet rs, boolean copy) throws SQLException {
        return new CashReceiptRecord(
                rs.getObject("receipt_id", UUID.class),
                rs.getString("receipt_number"),
                rs.getObject("transaction_id", UUID.class),
                rs.getObject("branch_id", UUID.class),
                rs.getInt("reprint_count"),
                rs.getString("snapshot_json"),
                rs.getTimestamp("issued_at").toInstant(),
                copy);
    }
}
