package com.banking.platform.account.persistence;

import com.banking.platform.account.application.port.out.AccountRepository;
import com.banking.platform.account.domain.AccountResponse;
import com.banking.platform.account.domain.AccountStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcAccountRepository implements AccountRepository {
    private static final RowMapper<AccountResponse> ROW_MAPPER =
            JdbcAccountRepository::mapAccount;

    private final JdbcTemplate jdbcTemplate;

    public JdbcAccountRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public AccountResponse create(UUID accountId, String accountNumber, UUID partyId) {
        jdbcTemplate.update("""
                INSERT INTO account_schema.account
                    (account_id, account_number, party_id, account_type, status, currency)
                VALUES (?, ?, ?, 'PAYMENT', 'ACTIVE', 'VND')
                """, accountId, accountNumber, partyId);
        return findById(accountId).orElseThrow();
    }

    @Override
    public void recordCreated(UUID accountId, UUID partyId, String actor, String correlationId) {
        jdbcTemplate.update("""
                INSERT INTO account_schema.account_audit
                    (audit_id, account_id, party_id, actor, action, account_type,
                     currency, status, correlation_id)
                VALUES (?, ?, ?, ?, 'ACCOUNT_CREATE', 'PAYMENT', 'VND', 'ACTIVE', ?)
                """, UUID.randomUUID(), accountId, partyId, actor, correlationId);
    }

    @Override
    public Optional<AccountResponse> findById(UUID accountId) {
        return jdbcTemplate.query("""
                SELECT account_id, account_number, party_id, account_type, status, currency,
                       created_at, updated_at
                FROM account_schema.account
                WHERE account_id = ?
                """, ROW_MAPPER, accountId).stream().findFirst();
    }

    @Override
    public List<AccountResponse> findByPartyId(UUID partyId) {
        return jdbcTemplate.query("""
                SELECT account_id, account_number, party_id, account_type, status, currency,
                       created_at, updated_at
                FROM account_schema.account
                WHERE party_id = ?
                ORDER BY created_at, account_id
                """, ROW_MAPPER, partyId);
    }

    @Override
    public List<StaffAccountRow> searchForStaff(
            UUID branchId,
            UUID partyId,
            AccountStatus status,
            String query,
            int offset,
            int limit) {
        List<Object> params = new ArrayList<>();
        String where = buildStaffWhere(branchId, partyId, status, query, params);
        params.add(limit);
        params.add(offset);
        String sql = """
                SELECT a.account_id, a.account_number, a.party_id, a.account_type,
                       a.status, a.currency, r.branch_id, a.created_at, a.updated_at
                FROM account_schema.account a
                LEFT JOIN account_schema.account_opening_request r
                  ON r.account_id = a.account_id AND r.status = 'COMPLETED'
                """ + where + """
                 ORDER BY a.created_at DESC, a.account_id DESC
                LIMIT ? OFFSET ?
                """;
        return jdbcTemplate.query(sql, (rs, rowNum) -> new StaffAccountRow(
                rs.getObject("account_id", UUID.class),
                rs.getString("account_number"),
                rs.getObject("party_id", UUID.class),
                rs.getString("account_type"),
                AccountStatus.valueOf(rs.getString("status")),
                rs.getString("currency"),
                rs.getObject("branch_id", UUID.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class),
                rs.getObject("updated_at", java.time.OffsetDateTime.class)), params.toArray());
    }

    @Override
    public long countForStaff(
            UUID branchId,
            UUID partyId,
            AccountStatus status,
            String query) {
        List<Object> params = new ArrayList<>();
        String where = buildStaffWhere(branchId, partyId, status, query, params);
        String sql = """
                SELECT count(*)
                FROM account_schema.account a
                LEFT JOIN account_schema.account_opening_request r
                  ON r.account_id = a.account_id AND r.status = 'COMPLETED'
                """ + where;
        Long count = jdbcTemplate.queryForObject(sql, Long.class, params.toArray());
        return count == null ? 0L : count;
    }

    private String buildStaffWhere(
            UUID branchId,
            UUID partyId,
            AccountStatus status,
            String query,
            List<Object> params) {
        StringBuilder where = new StringBuilder("WHERE ");
        if (partyId != null) {
            where.append("a.party_id = ? AND (r.branch_id = ? OR r.branch_id IS NULL)");
            params.add(partyId);
            params.add(branchId);
        } else {
            where.append("r.branch_id = ?");
            params.add(branchId);
        }
        if (status != null) {
            where.append(" AND a.status = ?");
            params.add(status.name());
        }
        if (query != null && !query.isBlank()) {
            String trimmed = query.trim();
            if (trimmed.length() <= 4) {
                where.append(" AND (LOWER(a.account_id::text) LIKE LOWER(?) OR LOWER(RIGHT(a.account_number, length(?))) = LOWER(?))");
                params.add(trimmed + "%");
                params.add(trimmed);
                params.add(trimmed);
            } else {
                where.append(" AND LOWER(a.account_id::text) LIKE LOWER(?)");
                params.add(trimmed + "%");
            }
        }
        return where.toString();
    }

    @Override
    public boolean transition(UUID accountId, AccountStatus fromStatus, AccountStatus toStatus,
                              String reason, String actor, String correlationId) {
        int updated = jdbcTemplate.update("""
                UPDATE account_schema.account
                SET status = ?, updated_at = CURRENT_TIMESTAMP
                WHERE account_id = ? AND status = ?
                """, toStatus.name(), accountId, fromStatus.name());
        if (updated == 1) {
            jdbcTemplate.update("""
                    INSERT INTO account_schema.account_status_history
                        (history_id, account_id, from_status, to_status, reason, actor, correlation_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), accountId, fromStatus.name(), toStatus.name(),
                    reason, actor, correlationId);
        }
        return updated == 1;
    }

    private static AccountResponse mapAccount(ResultSet rs, int rowNum) throws SQLException {
        return new AccountResponse(
                rs.getObject("account_id", UUID.class),
                rs.getString("account_number"),
                rs.getObject("party_id", UUID.class),
                rs.getString("account_type"),
                AccountStatus.valueOf(rs.getString("status")),
                rs.getString("currency"),
                rs.getObject("created_at", java.time.OffsetDateTime.class),
                rs.getObject("updated_at", java.time.OffsetDateTime.class));
    }
}
