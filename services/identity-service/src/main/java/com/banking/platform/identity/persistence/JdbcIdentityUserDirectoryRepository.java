package com.banking.platform.identity.persistence;

import com.banking.platform.identity.application.port.out.IdentityUserDirectoryRepository;
import com.banking.platform.identity.domain.IdentityMapping;
import com.banking.platform.identity.domain.IdentityRoleAssignmentSummary;
import com.banking.platform.identity.domain.IdentityStatus;
import com.banking.platform.identity.domain.ScopeType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcIdentityUserDirectoryRepository implements IdentityUserDirectoryRepository {

    private static final RowMapper<IdentityMapping> IDENTITY_MAPPING_ROW_MAPPER =
            (resultSet, rowNumber) -> new IdentityMapping(
                    resultSet.getObject("user_id", UUID.class),
                    resultSet.getObject("party_id", UUID.class),
                    IdentityStatus.valueOf(resultSet.getString("status")));

    private static final RowMapper<IdentityRoleAssignmentSummary> ROLE_ASSIGNMENT_ROW_MAPPER =
            (resultSet, rowNumber) -> new IdentityRoleAssignmentSummary(
                    resultSet.getString("role_code"),
                    resultSet.getString("display_name"),
                    resultSet.getInt("role_version"),
                    ScopeType.valueOf(resultSet.getString("scope_type")),
                    resultSet.getString("scope_id"),
                    resultSet.getString("assignment_status"),
                    resultSet.getTimestamp("valid_from").toInstant(),
                    nullableInstant(resultSet, "expires_at"));

    private final JdbcTemplate jdbcTemplate;

    public JdbcIdentityUserDirectoryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public boolean hasActivePartyAccess(UUID operatorUserId) {
        Boolean hasAccess = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM identity_schema.identity_directory_party_access
                    WHERE operator_user_id = ? AND status = 'ACTIVE'
                )
                """, Boolean.class, operatorUserId);
        return Boolean.TRUE.equals(hasAccess);
    }

    @Override
    public List<IdentityMapping> findUsers(
            UUID operatorUserId, UUID targetUserId, int offset, int limit) {
        String targetFilter = targetUserId == null ? "" : "AND mapping.user_id = ? ";
        List<Object> parameters = new ArrayList<>();
        parameters.add(operatorUserId);
        if (targetUserId != null) {
            parameters.add(targetUserId);
        }
        parameters.add(limit);
        parameters.add(offset);

        return jdbcTemplate.query("""
                SELECT mapping.user_id, mapping.party_id, mapping.status
                FROM identity_schema.user_identity mapping
                WHERE EXISTS (
                    SELECT 1
                    FROM identity_schema.identity_directory_party_access access
                    WHERE access.operator_user_id = ?
                      AND access.party_id = mapping.party_id
                      AND access.status = 'ACTIVE'
                )
                """ + targetFilter + """
                ORDER BY mapping.user_id
                LIMIT ? OFFSET ?
                """, IDENTITY_MAPPING_ROW_MAPPER, parameters.toArray());
    }

    @Override
    public long countUsers(UUID operatorUserId, UUID targetUserId) {
        if (targetUserId == null) {
            Long count = jdbcTemplate.queryForObject("""
                    SELECT count(*)
                    FROM identity_schema.user_identity mapping
                    WHERE EXISTS (
                        SELECT 1
                        FROM identity_schema.identity_directory_party_access access
                        WHERE access.operator_user_id = ?
                          AND access.party_id = mapping.party_id
                          AND access.status = 'ACTIVE'
                    )
                    """, Long.class, operatorUserId);
            return count == null ? 0 : count;
        }

        Long count = jdbcTemplate.queryForObject("""
                SELECT count(*)
                FROM identity_schema.user_identity mapping
                WHERE mapping.user_id = ?
                  AND EXISTS (
                      SELECT 1
                      FROM identity_schema.identity_directory_party_access access
                      WHERE access.operator_user_id = ?
                        AND access.party_id = mapping.party_id
                        AND access.status = 'ACTIVE'
                  )
                """, Long.class, targetUserId, operatorUserId);
        return count == null ? 0 : count;
    }

    @Override
    public List<IdentityMapping> findAllForAdmin(
            UUID targetUserId, IdentityStatus status, int offset, int limit) {
        List<Object> params = new ArrayList<>();
        String where = buildAdminWhere(targetUserId, status, params);
        params.add(limit);
        params.add(offset);
        return jdbcTemplate.query("""
                SELECT mapping.user_id, mapping.party_id, mapping.status
                FROM identity_schema.user_identity mapping
                """ + where + """
                ORDER BY mapping.user_id
                LIMIT ? OFFSET ?
                """, IDENTITY_MAPPING_ROW_MAPPER, params.toArray());
    }

    @Override
    public long countAllForAdmin(UUID targetUserId, IdentityStatus status) {
        List<Object> params = new ArrayList<>();
        String where = buildAdminWhere(targetUserId, status, params);
        Long count = jdbcTemplate.queryForObject("""
                SELECT count(*)
                FROM identity_schema.user_identity mapping
                """ + where, Long.class, params.toArray());
        return count == null ? 0 : count;
    }

    private String buildAdminWhere(
            UUID targetUserId, IdentityStatus status, List<Object> params) {
        List<String> clauses = new ArrayList<>();
        if (targetUserId != null) {
            clauses.add("mapping.user_id = ?");
            params.add(targetUserId);
        }
        if (status != null) {
            clauses.add("mapping.status = ?");
            params.add(status.name());
        }
        return clauses.isEmpty() ? "" : "WHERE " + String.join(" AND ", clauses) + " ";
    }

    @Override
    public Map<UUID, List<IdentityRoleAssignmentSummary>> findAssignments(List<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = userIds.stream().map(ignored -> "?").collect(Collectors.joining(", "));
        Object[] parameters = userIds.toArray();
        Map<UUID, List<IdentityRoleAssignmentSummary>> assignments = new HashMap<>();
        jdbcTemplate.query("""
                SELECT assignment.user_id, role_catalog.role_code, role_catalog.display_name,
                       role_version.version AS role_version, assignment.scope_type,
                       assignment.scope_id, assignment.status AS assignment_status,
                       assignment.valid_from, assignment.expires_at
                FROM identity_schema.role_assignment assignment
                JOIN identity_schema.role_version role_version
                  ON role_version.role_version_id = assignment.role_version_id
                JOIN identity_schema.role_catalog role_catalog
                  ON role_catalog.role_code = role_version.role_code
                WHERE assignment.user_id IN (
                """ + placeholders + """
                )
                ORDER BY assignment.user_id, assignment.assigned_at DESC, assignment.assignment_id
                """, resultSet -> {
            UUID userId = resultSet.getObject("user_id", UUID.class);
            assignments.computeIfAbsent(userId, ignored -> new ArrayList<>())
                    .add(ROLE_ASSIGNMENT_ROW_MAPPER.mapRow(resultSet, resultSet.getRow()));
        }, parameters);
        return assignments;
    }

    private static java.time.Instant nullableInstant(ResultSet resultSet, String column)
            throws SQLException {
        Timestamp timestamp = resultSet.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant();
    }
}
