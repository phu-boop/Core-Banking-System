package com.banking.platform.party.persistence;

import com.banking.platform.party.application.CreatePartyCommand;
import com.banking.platform.party.application.UpdatePartyCommand;
import com.banking.platform.party.application.port.out.PartyRepository;
import com.banking.platform.party.domain.PartyResponse;
import com.banking.platform.party.domain.PartyStatus;
import com.banking.platform.party.domain.PartySummaryResponse;
import com.banking.platform.party.domain.PartyType;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcPartyRepository implements PartyRepository {
    private final JdbcTemplate jdbcTemplate;

    public JdbcPartyRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public PartyResponse create(UUID partyId, CreatePartyCommand command) {
        Instant now = Instant.now();
        jdbcTemplate.update("""
                INSERT INTO party_schema.party
                    (party_id, party_type, status, display_name, managing_branch_id, version, created_at, updated_at)
                VALUES (?, ?, 'ACTIVE', ?, ?, 0, ?, ?)
                """,
                partyId, command.partyType().name(), command.displayName(),
                command.managingBranchId(), Timestamp.from(now), Timestamp.from(now));

        if (command.partyType() == PartyType.INDIVIDUAL && command.individualProfile() != null) {
            var profile = command.individualProfile();
            jdbcTemplate.update("""
                    INSERT INTO party_schema.individual_profile
                        (party_id, first_name, last_name, date_of_birth, national_id_hash)
                    VALUES (?, ?, ?, ?, ?)
                    """, partyId, profile.firstName(), profile.lastName(),
                    profile.dateOfBirth(), profile.nationalIdHash());
        }
        return findById(partyId).orElseThrow();
    }

    public Optional<PartyResponse> findById(UUID partyId) {
        var rows = jdbcTemplate.query("""
                SELECT party_id, party_type, status, display_name, managing_branch_id,
                       version, created_at, updated_at
                FROM party_schema.party
                WHERE party_id = ?
                """,
                (rs, rowNum) -> new PartyResponse(
                        rs.getObject("party_id", UUID.class),
                        PartyType.valueOf(rs.getString("party_type")),
                        PartyStatus.valueOf(rs.getString("status")),
                        rs.getString("display_name"),
                        rs.getObject("managing_branch_id", UUID.class),
                        rs.getLong("version"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("updated_at").toInstant()),
                partyId);
        return rows.stream().findFirst();
    }

    @Override
    public List<PartySummaryResponse> searchByBranch(
            UUID branchId, String query, PartyType partyType, PartyStatus status, int limit) {
        List<Object> params = new ArrayList<>();
        String where = buildBranchFilter(branchId, query, partyType, status, params);
        params.add(limit);
        return jdbcTemplate.query("""
                SELECT party_id, party_type, status, display_name, managing_branch_id, created_at
                FROM party_schema.party
                """ + where + """
                ORDER BY created_at DESC, party_id ASC
                LIMIT ?
                """,
                (rs, rowNum) -> new PartySummaryResponse(
                        rs.getObject("party_id", UUID.class),
                        PartyType.valueOf(rs.getString("party_type")),
                        PartyStatus.valueOf(rs.getString("status")),
                        rs.getString("display_name"),
                        rs.getObject("managing_branch_id", UUID.class),
                        rs.getTimestamp("created_at").toInstant()),
                params.toArray());
    }

    @Override
    public long countByBranch(
            UUID branchId, String query, PartyType partyType, PartyStatus status) {
        List<Object> params = new ArrayList<>();
        String where = buildBranchFilter(branchId, query, partyType, status, params);
        Long total = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM party_schema.party " + where,
                Long.class,
                params.toArray());
        return total == null ? 0L : total;
    }

    @Override
    public List<PartySummaryResponse> findDuplicateCandidates(
            UUID branchId, String displayName, PartyType partyType, String nationalIdHash) {
        boolean hasHash = nationalIdHash != null && !nationalIdHash.isBlank();
        String sql = hasHash
                ? """
                SELECT DISTINCT p.party_id, p.party_type, p.status, p.display_name, p.managing_branch_id, p.created_at
                FROM party_schema.party p
                LEFT JOIN party_schema.individual_profile ip ON ip.party_id = p.party_id
                WHERE p.managing_branch_id = ?
                  AND p.party_type = ?
                  AND (LOWER(btrim(p.display_name)) = LOWER(btrim(?)) OR ip.national_id_hash = ?)
                ORDER BY p.created_at DESC
                LIMIT 10
                """
                : """
                SELECT party_id, party_type, status, display_name, managing_branch_id, created_at
                FROM party_schema.party
                WHERE managing_branch_id = ?
                  AND party_type = ?
                  AND LOWER(btrim(display_name)) = LOWER(btrim(?))
                ORDER BY created_at DESC
                LIMIT 10
                """;
        Object[] args = hasHash
                ? new Object[]{branchId, partyType.name(), displayName, nationalIdHash.trim()}
                : new Object[]{branchId, partyType.name(), displayName};
        return jdbcTemplate.query(
                sql,
                (rs, rowNum) -> new PartySummaryResponse(
                        rs.getObject("party_id", UUID.class),
                        PartyType.valueOf(rs.getString("party_type")),
                        PartyStatus.valueOf(rs.getString("status")),
                        rs.getString("display_name"),
                        rs.getObject("managing_branch_id", UUID.class),
                        rs.getTimestamp("created_at").toInstant()),
                args);
    }

    private static String buildBranchFilter(
            UUID branchId, String query, PartyType partyType, PartyStatus status,
            List<Object> params) {
        StringBuilder where = new StringBuilder(" WHERE managing_branch_id = ? ");
        params.add(branchId);
        if (partyType != null) {
            where.append(" AND party_type = ? ");
            params.add(partyType.name());
        }
        if (status != null) {
            where.append(" AND status = ? ");
            params.add(status.name());
        }
        if (query != null && !query.isBlank()) {
            String escaped = escapeLike(query);
            where.append(" AND (display_name ILIKE ? ESCAPE '\\' OR party_id::text ILIKE ? ESCAPE '\\') ");
            params.add("%" + escaped + "%");
            params.add(escaped + "%");
        }
        return where.toString();
    }

    private static String escapeLike(String raw) {
        return raw.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    @Transactional
    public int update(UUID partyId, UpdatePartyCommand command) {
        return jdbcTemplate.update("""
                UPDATE party_schema.party
                SET display_name = ?, managing_branch_id = ?, version = version + 1,
                    updated_at = CURRENT_TIMESTAMP
                WHERE party_id = ? AND version = ?
                """, command.displayName(), command.managingBranchId(),
                partyId, command.version());
    }

    @Override
    public void recordAudit(String actor, String action, String resourceId, String result,
                            String correlationId, UUID partyId, UUID branchId) {
        jdbcTemplate.update("""
                INSERT INTO party_schema.party_audit
                    (audit_id, actor, action, resource_type, resource_id, result,
                     timestamp, correlation_id, party_id, branch_id)
                VALUES (?, ?, ?, 'PARTY', ?, ?, CURRENT_TIMESTAMP, ?, ?, ?)
                """, UUID.randomUUID(), actor, action, resourceId, result, correlationId, partyId, branchId);
    }
}
