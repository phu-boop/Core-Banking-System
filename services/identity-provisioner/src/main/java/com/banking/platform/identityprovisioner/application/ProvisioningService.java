package com.banking.platform.identityprovisioner.application;

import com.banking.platform.identityprovisioner.domain.AssignableRoleVersionListResponse;
import com.banking.platform.identityprovisioner.domain.AssignableRoleVersionResponse;
import com.banking.platform.identityprovisioner.domain.ProvisioningCommand;
import com.banking.platform.identityprovisioner.domain.ProvisioningPreview;
import com.banking.platform.identityprovisioner.domain.ProvisioningResponse;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.AssignmentSummary;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.Operator;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.RoleVersion;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.StoredRequest;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.Target;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.oauth2.jwt.Jwt;

@Service
public class ProvisioningService {
    private static final Set<String> SUPPORTED_ACTIONS = Set.of("ASSIGN_ROLE", "REVOKE_ASSIGNMENT");
    private static final Set<String> SUPPORTED_SCOPES = Set.of("SELF", "ACCOUNT", "BRANCH");
    private final ProvisioningRepository repository;
    private final ObjectMapper objectMapper;

    public ProvisioningService(ProvisioningRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public ProvisioningPreview dryRun(ProvisioningCommand command, Jwt actor) {
        Operator operator = requireActiveOperator(actor);
        ValidatedCommand validated = validate(command);
        return new ProvisioningPreview(
                validated.action(),
                validated.target().userId(),
                validated.target().status(),
                validated.roleVersion() == null ? null : validated.roleVersion().roleVersionId(),
                validated.roleVersion() == null ? null : validated.roleVersion().roleCode(),
                "ASSIGN_ROLE".equals(validated.action()) ? command.scopeType() : null,
                "ASSIGN_ROLE".equals(validated.action()) ? command.scopeId() : null,
                true,
                payloadHash(command));
    }

    @Transactional
    public ProvisioningResponse submit(
            ProvisioningCommand command, Jwt actor, String idempotencyKey, String correlationId) {
        Operator operator = requireActiveOperator(actor);
        ValidatedCommand validated = validate(command);
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        String actorSubject = actorSubject(actor);
        String hash = payloadHash(command);

        UUID requestId = UUID.randomUUID();
        var submission = repository.insertRequest(
                requestId,
                normalizedKey,
                actorSubject,
                validated.target().userId(),
                validated.action(),
                command,
                hash,
                correlationId);
        if (!submission.request().payloadHash().equals(hash)) {
            throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                    "Idempotency-Key was already used with a different payload");
        }
        if (submission.created()) {
            repository.insertAudit(
                    actorSubject, null, validated.target().userId(),
                    "SUBMIT:" + validated.action(), null, writeJson(command),
                    command.reason().trim(), command.ticketReference().trim(),
                    "SUCCESS", correlationId);
        }
        return submission.request().response();
    }

    @Transactional(readOnly = true)
    public ProvisioningResponse get(UUID requestId, Jwt actor) {
        requireActiveOperator(actor);
        return repository.findRequest(requestId, false)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "REQUEST_NOT_FOUND",
                        "Provisioning request was not found"))
                .response();
    }

    @Transactional(readOnly = true)
    public AssignableRoleVersionListResponse listAssignableRoleVersions(Jwt actor) {
        requireActiveOperator(actor);
        List<AssignableRoleVersionResponse> items = repository.findAssignableRoleVersions()
                .stream()
                .map(rv -> new AssignableRoleVersionResponse(
                        rv.roleVersionId(),
                        rv.roleCode(),
                        rv.displayName(),
                        rv.category(),
                        rv.version(),
                        rv.status()))
                .toList();
        return new AssignableRoleVersionListResponse(items);
    }

    @Transactional(readOnly = true)
    public ProvisioningRequestPage listRequests(String status, int page, int size, Jwt actor) {
        requireActiveOperator(actor);
        if (page < 0 || page > 10_000) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "page must be 0..10000");
        }
        if (size < 1 || size > 100) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "size must be 1..100");
        }
        String normalizedStatus = status == null || status.isBlank() ? null : status.trim().toUpperCase(java.util.Locale.ROOT);
        int offset = page * size;
        List<ProvisioningResponse> items = repository.listRequests(normalizedStatus, offset, size)
                .stream()
                .map(StoredRequest::response)
                .toList();
        long total = repository.countRequests(normalizedStatus);
        return new ProvisioningRequestPage(items, page, size, total);
    }

    @Transactional(readOnly = true)
    public List<AssignmentSummary> listActiveAssignments(UUID userId, Jwt actor) {
        requireActiveOperator(actor);
        if (userId == null) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "userId is required");
        }
        return repository.findActiveAssignmentsByUser(userId);
    }

    public record ProvisioningRequestPage(
            List<ProvisioningResponse> items, int page, int size, long total) {
    }

    @Transactional
    public ProvisioningResponse approve(
            UUID requestId, String payloadHash, Jwt actor, String correlationId) {
        Operator approver = requireActiveOperator(actor);
        StoredRequest request = repository.findRequest(requestId, true)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "REQUEST_NOT_FOUND",
                        "Provisioning request was not found"));
        requireHash(request.payloadHash(), payloadHash);
        if (!"PENDING_APPROVAL".equals(request.status())) {
            throw failure(HttpStatus.CONFLICT, "REQUEST_NOT_PENDING",
                    "Provisioning request is not pending approval");
        }
        if (!SUPPORTED_ACTIONS.contains(request.action())) {
            throw failure(HttpStatus.UNPROCESSABLE_ENTITY, "ACTION_NOT_SUPPORTED",
                    "This action is not supported by the current provisioning release");
        }
        if (request.actorSubject().equals(actorSubject(actor))) {
            throw failure(HttpStatus.FORBIDDEN, "SEPARATION_OF_DUTIES",
                    "Approver must be a different Identity principal");
        }
        repository.insertApproval(
                UUID.randomUUID(), requestId, actorSubject(actor), approver.userId(), request.payloadHash());
        repository.updateRequestStatus(requestId, "APPROVED");
        repository.insertAudit(
                actorSubject(actor), request.actorSubject(), request.targetUserId(),
                "APPROVE:" + request.action(), null,
                writeJson(Map.of("payloadHash", request.payloadHash())),
                request.reason(), request.ticketReference(), "SUCCESS", correlationId);
        return repository.findRequest(requestId, false).orElseThrow().response();
    }

    @Transactional
    public ProvisioningResponse apply(
            UUID requestId, String payloadHash, Jwt actor, String correlationId) {
        Operator operator = requireActiveOperator(actor);
        StoredRequest request = repository.findRequest(requestId, true)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "REQUEST_NOT_FOUND",
                        "Provisioning request was not found"));
        requireHash(request.payloadHash(), payloadHash);
        if ("COMPLETED".equals(request.status())) {
            return request.response();
        }
        if (!"APPROVED".equals(request.status())) {
            throw failure(HttpStatus.CONFLICT, "REQUEST_NOT_APPROVED",
                    "Provisioning request must be approved before application");
        }
        UUID approverUserId = repository.findApproverUserId(requestId)
                .orElseThrow(() -> failure(HttpStatus.CONFLICT, "APPROVAL_MISSING",
                        "Approved request has no approval record"));
        if (operator.userId().equals(approverUserId)) {
            throw failure(HttpStatus.FORBIDDEN, "SEPARATION_OF_DUTIES",
                    "The approver cannot apply their own approved request");
        }

        ProvisioningCommand command = readCommand(request.payloadJson());
        ValidatedCommand validated = validate(command);
        UUID operationId = UUID.randomUUID();
        repository.createOperation(operationId, requestId, correlationId);
        repository.updateRequestStatus(requestId, "APPLYING");

        String beforeState;
        String afterState;
        if ("ASSIGN_ROLE".equals(request.action())) {
            beforeState = "null";
            UUID assignmentId = repository.insertRoleAssignment(request, operator.userId(), command);
            afterState = writeJson(Map.of(
                    "assignmentId", assignmentId,
                    "userId", request.targetUserId(),
                    "roleVersionId", command.roleVersionId(),
                    "scopeType", command.scopeType(),
                    "scopeId", command.scopeId(),
                    "status", "ACTIVE"));
        } else if ("REVOKE_ASSIGNMENT".equals(request.action())) {
            var assignment = repository.findActiveAssignment(command.assignmentId(), request.targetUserId())
                    .orElseThrow(() -> failure(HttpStatus.CONFLICT, "ASSIGNMENT_NOT_ACTIVE",
                            "Role Assignment is missing, inactive, or belongs to another user"));
            beforeState = writeJson(assignment);
            if (repository.revokeAssignment(request, operator.userId(), command) != 1) {
                throw failure(HttpStatus.CONFLICT, "ASSIGNMENT_NOT_ACTIVE",
                        "Role Assignment is no longer active");
            }
            afterState = writeJson(Map.of(
                    "assignmentId", command.assignmentId(),
                    "status", "REVOKED"));
        } else {
            throw failure(HttpStatus.UNPROCESSABLE_ENTITY, "ACTION_NOT_SUPPORTED",
                    "This action is not supported by the current provisioning release");
        }

        repository.completeOperation(requestId);
        repository.updateRequestStatus(requestId, "COMPLETED");
        repository.insertAudit(
                actorSubject(actor), request.actorSubject(), request.targetUserId(),
                "APPLY:" + request.action(), beforeState, afterState,
                request.reason(), request.ticketReference(), "SUCCESS", correlationId);
        return repository.findRequest(requestId, false).orElseThrow().response();
    }

    private ValidatedCommand validate(ProvisioningCommand command) {
        if (command == null || command.action() == null) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "action is required");
        }
        String action = command.action().trim().toUpperCase(java.util.Locale.ROOT);
        if (!action.equals(command.action())) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_ACTION",
                    "action must use its canonical uppercase value");
        }
        if (!SUPPORTED_ACTIONS.contains(action)) {
            throw failure(HttpStatus.UNPROCESSABLE_ENTITY, "ACTION_NOT_SUPPORTED",
                    "Only ASSIGN_ROLE and REVOKE_ASSIGNMENT are enabled in this release");
        }
        if (command.targetUserId() == null) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "targetUserId is required");
        }
        requireText(command.reason(), "reason");
        requireText(command.ticketReference(), "ticketReference");

        Target target = repository.findActiveTarget(command.targetUserId())
                .filter(row -> "ACTIVE".equals(row.status()))
                .orElseThrow(() -> failure(HttpStatus.UNPROCESSABLE_ENTITY, "TARGET_NOT_ACTIVE",
                        "Target Identity mapping is missing or inactive"));

        if ("ASSIGN_ROLE".equals(action)) {
            if (command.roleVersionId() == null) {
                throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "roleVersionId is required");
            }
            if (!SUPPORTED_SCOPES.contains(command.scopeType())) {
                throw failure(HttpStatus.UNPROCESSABLE_ENTITY, "SCOPE_NOT_SUPPORTED",
                        "Only SELF, ACCOUNT, and BRANCH scopes are supported");
            }
            if ("SELF".equals(command.scopeType())) {
                if (target.partyId() == null
                        || !target.partyId().toString().equals(command.scopeId())) {
                    throw failure(HttpStatus.UNPROCESSABLE_ENTITY, "SCOPE_MISMATCH",
                            "SELF scopeId must equal the target Identity mapping partyId");
                }
            } else {
                requireResourceScopeId(command.scopeId());
            }
            if (command.validFrom() == null || command.expiresAt() != null
                    && !command.expiresAt().isAfter(command.validFrom())) {
                throw failure(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_VALIDITY",
                        "validFrom is required and expiresAt must be later than validFrom");
            }
            RoleVersion roleVersion = repository.findAssignableRoleVersion(command.roleVersionId())
                    .filter(version -> version.permissionCount() > 0
                            && version.permissionCount() == version.activePermissionCount())
                    .orElseThrow(() -> failure(HttpStatus.UNPROCESSABLE_ENTITY, "ROLE_VERSION_NOT_ASSIGNABLE",
                            "Role Version must be published, active, and contain only active permissions"));
            return new ValidatedCommand(action, target, roleVersion);
        }

        if (command.assignmentId() == null) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "assignmentId is required");
        }
        var assignment = repository.findActiveAssignment(command.assignmentId(), target.userId())
                .orElseThrow(() -> failure(HttpStatus.UNPROCESSABLE_ENTITY, "ASSIGNMENT_NOT_ACTIVE",
                        "Role Assignment is missing, inactive, or belongs to another user"));
        if (!SUPPORTED_SCOPES.contains(assignment.scopeType())
                || "SELF".equals(assignment.scopeType())
                && (target.partyId() == null
                    || !target.partyId().toString().equals(assignment.scopeId()))) {
            throw failure(HttpStatus.UNPROCESSABLE_ENTITY, "ASSIGNMENT_NOT_ACTIVE",
                    "Only an active supported Assignment can be revoked");
        }
        return new ValidatedCommand(action, target, null);
    }

    private void requireResourceScopeId(String scopeId) {
        try {
            if (scopeId == null || !UUID.fromString(scopeId).toString().equals(scopeId)) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException exception) {
            throw failure(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_SCOPE_ID",
                    "ACCOUNT and BRANCH scopeId values must be canonical UUIDs");
        }
    }

    private Operator requireActiveOperator(Jwt actor) {
        return repository.findActiveOperator(actor.getIssuer().toString(), actor.getSubject())
                .orElseThrow(() -> failure(HttpStatus.FORBIDDEN, "IDENTITY_NOT_ACTIVE",
                        "Operator must have an active Identity mapping"));
    }

    private String payloadHash(ProvisioningCommand command) {
        try {
            JsonNode tree = objectMapper.valueToTree(command);
            byte[] canonical = objectMapper.writeValueAsBytes(canonicalize(tree));
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(canonical));
        } catch (JsonProcessingException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Cannot canonicalize provisioning payload", exception);
        }
    }

    private JsonNode canonicalize(JsonNode node) {
        if (node.isObject()) {
            ObjectNode sorted = objectMapper.createObjectNode();
            TreeMap<String, JsonNode> fields = new TreeMap<>();
            Iterator<Map.Entry<String, JsonNode>> iterator = node.fields();
            while (iterator.hasNext()) {
                Map.Entry<String, JsonNode> field = iterator.next();
                fields.put(field.getKey(), canonicalize(field.getValue()));
            }
            fields.forEach(sorted::set);
            return sorted;
        }
        if (node.isArray()) {
            ArrayNode array = objectMapper.createArrayNode();
            node.forEach(value -> array.add(canonicalize(value)));
            return array;
        }
        return node;
    }

    private String actorSubject(Jwt actor) {
        return actor.getIssuer() + "\n" + actor.getSubject();
    }

    private String normalizeIdempotencyKey(String key) {
        if (key == null || key.isBlank() || key.trim().length() > 128) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key is required and must be at most 128 characters");
        }
        return key.trim();
    }

    private void requireHash(String expected, String provided) {
        if (provided == null || !expected.equals(provided)) {
            throw failure(HttpStatus.CONFLICT, "PAYLOAD_HASH_MISMATCH",
                    "Request payload hash does not match the immutable request");
        }
    }

    private void requireText(String value, String field) {
        if (value == null || value.isBlank() || value.trim().length() > 1024) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                    field + " is required and must be at most 1024 characters");
        }
    }

    private ProvisioningCommand readCommand(String payload) {
        try {
            return objectMapper.readValue(payload, ProvisioningCommand.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored provisioning request is invalid", exception);
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot serialize provisioning audit state", exception);
        }
    }

    private ProvisioningException failure(HttpStatus status, String code, String message) {
        return new ProvisioningException(status, code, message);
    }

    private record ValidatedCommand(String action, Target target, RoleVersion roleVersion) {}
}
