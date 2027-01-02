package com.banking.platform.identityprovisioner.application;

import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.Operator;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.RoleVersion;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningBranchClient;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient.CreateKeycloakUserRequest;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient.KeycloakUserInfo;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient.ProvisioningKeycloakException;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningPartyClient;
import com.banking.platform.identityprovisioner.config.ProvisionerSecurityProperties;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningRepository;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningRepository.IdempotencyRecord;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningRepository.StepRecord;
import com.banking.platform.identityprovisioner.domain.AssignableRoleVersionListResponse;
import com.banking.platform.identityprovisioner.domain.AssignableRoleVersionResponse;
import com.banking.platform.identityprovisioner.domain.CreateUserProvisioningRequest;
import com.banking.platform.identityprovisioner.domain.UserProvisioningActivateRequest;
import com.banking.platform.identityprovisioner.domain.UserProvisioningApplyRequest;
import com.banking.platform.identityprovisioner.domain.UserProvisioningDecisionRequest;
import com.banking.platform.identityprovisioner.domain.UserProvisioningListResponse;
import com.banking.platform.identityprovisioner.domain.UserProvisioningRequest;
import com.banking.platform.identityprovisioner.domain.UserProvisioningResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserProvisioningService {

    private static final Set<String> TERMINAL_STATUSES = Set.of("COMPLETED", "REJECTED", "CANCELLED");

    private final UserProvisioningRepository repository;
    private final UserProvisioningAuthorizationService authorizationService;
    private final UserProvisioningKeycloakClient keycloakClient;
    private final UserProvisioningPartyClient partyClient;
    private final UserProvisioningBranchClient branchClient;
    private final ProvisioningRepository provisioningRepository;
    private final ObjectMapper objectMapper;
    private final ProvisionerSecurityProperties securityProperties;
    private final String issuerUri;

    public UserProvisioningService(
            UserProvisioningRepository repository,
            UserProvisioningAuthorizationService authorizationService,
            UserProvisioningKeycloakClient keycloakClient,
            UserProvisioningPartyClient partyClient,
            UserProvisioningBranchClient branchClient,
            ProvisioningRepository provisioningRepository,
            ObjectMapper objectMapper,
            ProvisionerSecurityProperties securityProperties,
            @Value("${provisioner.security.issuer-uri}") String issuerUri) {
        this.repository = repository;
        this.authorizationService = authorizationService;
        this.keycloakClient = keycloakClient;
        this.partyClient = partyClient;
        this.branchClient = branchClient;
        this.provisioningRepository = provisioningRepository;
        this.objectMapper = objectMapper;
        this.securityProperties = securityProperties;
        this.issuerUri = issuerUri;
    }

    // ================================================================
    // CREATE REQUEST
    // ================================================================

    @Transactional
    public UserProvisioningResponse createRequest(
            CreateUserProvisioningRequest body,
            Jwt jwt,
            String idempotencyKey,
            String correlationId) {

        validateCreateRequest(body);
        String normKey = normalizeIdempotencyKey(idempotencyKey);
        String actorSubject = actorSubject(jwt);
        String payloadHash = payloadHash(body);

        Optional<IdempotencyRecord> existing = repository.findIdempotency(
                actorSubject, "USER_PROVISIONING_REQUEST", normKey);
        if (existing.isPresent()) {
            if (!existing.get().payloadHash().equals(payloadHash)) {
                throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                        "Idempotency-Key was already used with a different payload");
            }
            return deserializeResponse(existing.get().responseBody());
        }

        Operator operator = authorizationService.requireRequestGrant(jwt, body.branchId());

        branchClient.validateBranch(body.branchId(), correlationId);

        checkUsernameConflict(body.username());
        checkEmailConflict(body.email());
        checkCustomerRefConflict(body.customerRequestReference());

        if ("LINK_EXISTING_PARTY".equals(body.requestType())) {
            if (body.partyId() == null) {
                throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                        "partyId is required for LINK_EXISTING_PARTY");
            }
            partyClient.validateParty(body.partyId(), correlationId);
        }

        UUID targetUserId = UUID.randomUUID();
        UserProvisioningRequest request = new UserProvisioningRequest(
                UUID.randomUUID(),
                body.requestType(),
                "PENDING_APPROVAL",
                body.branchId(),
                "LINK_EXISTING_PARTY".equals(body.requestType()) ? body.partyId() : null,
                targetUserId,
                null,
                body.username().trim(),
                body.email().trim(),
                body.firstName(),
                body.lastName(),
                body.kycReference().trim(),
                body.customerRequestReference().trim(),
                body.initialRoleVersionId(),
                body.note(),
                partyDataJson(body),
                operator.userId(),
                actorSubject,
                null, null, null, null, null,
                null, null, null,
                null, null, null, null,
                payloadHash,
                correlationId,
                Instant.now(),
                Instant.now());

        UserProvisioningRequest saved = repository.insert(request);
        repository.insertAudit(
                saved.requestId(), saved.partyId(), saved.branchId(),
                actorSubject, operator.userId(),
                "REQUEST_CREATED", "SUCCESS", correlationId);

        UserProvisioningResponse response = saved.toResponseForViewer(operator.userId());
        repository.insertIdempotency(new IdempotencyRecord(
                actorSubject, "USER_PROVISIONING_REQUEST", normKey,
                payloadHash, serializeResponse(response)));
        return response;
    }

    // ================================================================
    // GET / LIST
    // ================================================================

    @Transactional(readOnly = true)
    public UserProvisioningResponse getRequest(UUID requestId, Jwt jwt) {
        UserProvisioningRequest request = repository.findById(requestId, false)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "REQUEST_NOT_FOUND",
                        "User provisioning request was not found"));
        boolean hasOperatorRole = hasClientRole(jwt, "operator") || hasClientRole(jwt, "approver");
        Operator viewer;
        if (!hasOperatorRole) {
            viewer = authorizationService.requireReadGrant(jwt, request.branchId());
        } else {
            viewer = authorizationService.requireOperatorRole(jwt);
        }
        return request.toResponseForViewer(viewer.userId());
    }

    @Transactional(readOnly = true)
    public UserProvisioningListResponse listRequests(
            UUID branchId, String status, int page, int size, Jwt jwt) {
        if (page < 0) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "page must be >= 0");
        }
        if (size < 1 || size > 100) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "size must be 1..100");
        }
        Operator viewer = authorizationService.requireReadGrant(jwt, branchId);
        int offset = page * size;
        List<UserProvisioningRequest> items = repository.listByBranch(branchId, status, offset, size);
        long total = repository.countByBranch(branchId, status);
        List<UserProvisioningResponse> responses = items.stream()
                .map(request -> request.toResponseForViewer(viewer.userId()))
                .toList();
        return new UserProvisioningListResponse(responses, page, size, total);
    }

    @Transactional(readOnly = true)
    public AssignableRoleVersionListResponse listAssignableRoleVersions(UUID branchId, Jwt jwt) {
        authorizationService.requireReadGrant(jwt, branchId);
        List<AssignableRoleVersionResponse> items = provisioningRepository
                .findAssignableRoleVersions()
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

    // ================================================================
    // DECISION (APPROVE / REJECT)
    // ================================================================

    @Transactional
    public UserProvisioningResponse decide(
            UUID requestId,
            UserProvisioningDecisionRequest body,
            Jwt jwt,
            String idempotencyKey,
            String correlationId) {

        validateDecision(body);
        String normKey = normalizeIdempotencyKey(idempotencyKey);
        String actorSubject = actorSubject(jwt);
        String payloadHash = payloadHash(body);

        Optional<IdempotencyRecord> existing = repository.findIdempotency(
                actorSubject, "USER_PROVISIONING_DECISION", normKey);
        if (existing.isPresent()) {
            if (!existing.get().payloadHash().equals(payloadHash)) {
                throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                        "Idempotency-Key was already used with a different payload");
            }
            return deserializeResponse(existing.get().responseBody()).withMaskedUsername();
        }

        UserProvisioningRequest request = repository.findById(requestId, true)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "REQUEST_NOT_FOUND",
                        "User provisioning request was not found"));

        Operator approver = authorizationService.requireApproveGrant(jwt, request.branchId());

        if (approver.userId().equals(request.initiatorUserId())) {
            throw failure(HttpStatus.FORBIDDEN, "SEPARATION_OF_DUTIES",
                    "Approver must be a different Identity principal from the initiator");
        }

        if (!"PENDING_APPROVAL".equals(request.status())) {
            throw failure(HttpStatus.CONFLICT, "REQUEST_NOT_PENDING",
                    "User provisioning request is not pending approval");
        }

        String newStatus = "APPROVE".equals(body.decision()) ? "APPROVED" : "REJECTED";
        repository.recordDecision(
                requestId, newStatus, body.decision(), body.reason(),
                approver.userId(), actorSubject);

        String auditAction = "APPROVE".equals(body.decision())
                ? "REQUEST_APPROVED" : "REQUEST_REJECTED";
        repository.insertAudit(
                requestId, request.partyId(), request.branchId(),
                actorSubject, approver.userId(),
                auditAction, "SUCCESS", correlationId);

        UserProvisioningRequest updated = repository.findById(requestId, false).orElseThrow();
        UserProvisioningResponse response = updated.toResponseForViewer(approver.userId());
        repository.insertIdempotency(new IdempotencyRecord(
                actorSubject, "USER_PROVISIONING_DECISION", normKey,
                payloadHash, serializeResponse(response)));
        return response;
    }

    @Transactional
    public UserProvisioningResponse cancelRequest(
            UUID requestId,
            Jwt jwt,
            String idempotencyKey,
            String correlationId) {

        String normKey = normalizeIdempotencyKey(idempotencyKey);
        String actorSubject = actorSubject(jwt);
        String payloadHash = payloadHash(requestId);
        String operation = "USER_PROVISIONING_CANCEL";

        Optional<IdempotencyRecord> existing = repository.findIdempotency(
                actorSubject, operation, normKey);
        if (existing.isPresent()) {
            if (!existing.get().payloadHash().equals(payloadHash)) {
                throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                        "Idempotency-Key was already used with a different payload");
            }
            return deserializeResponse(existing.get().responseBody());
        }

        UserProvisioningRequest request = repository.findById(requestId, true)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "REQUEST_NOT_FOUND",
                        "User provisioning request was not found"));
        existing = repository.findIdempotency(actorSubject, operation, normKey);
        if (existing.isPresent()) {
            if (!existing.get().payloadHash().equals(payloadHash)) {
                throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                        "Idempotency-Key was already used with a different payload");
            }
            return deserializeResponse(existing.get().responseBody());
        }
        Operator maker = authorizationService.requireRequestGrant(jwt, request.branchId());

        if (!actorSubject.equals(request.initiatorActor())
                || !maker.userId().equals(request.initiatorUserId())) {
            throw failure(HttpStatus.FORBIDDEN, "REQUEST_NOT_MAKER",
                    "Only the original maker may cancel this request");
        }
        if (!"PENDING_APPROVAL".equals(request.status())) {
            throw failure(HttpStatus.CONFLICT, "REQUEST_NOT_PENDING",
                    "Only a pending user provisioning request can be cancelled");
        }

        repository.updateStatus(requestId, "CANCELLED");
        repository.insertAudit(
                requestId, request.partyId(), request.branchId(),
                actorSubject, maker.userId(),
                "REQUEST_CANCELLED", "SUCCESS", correlationId);

        UserProvisioningRequest updated = repository.findById(requestId, false).orElseThrow();
        UserProvisioningResponse response = updated.toResponseForViewer(maker.userId());
        repository.insertIdempotency(new IdempotencyRecord(
                actorSubject, operation, normKey, payloadHash, serializeResponse(response)));

        return response;
    }

    // ================================================================
    // APPLY
    // ================================================================

    public UserProvisioningResponse apply(
            UUID requestId,
            UserProvisioningApplyRequest body,
            Jwt jwt,
            String idempotencyKey,
            String correlationId) {

        String normKey = normalizeIdempotencyKey(idempotencyKey);
        String actorSubject = actorSubject(jwt);
        Operator operator = authorizationService.requireOperatorRole(jwt);

        Optional<IdempotencyRecord> existing = repository.findIdempotency(
                actorSubject, "USER_PROVISIONING_APPLY", normKey);

        UserProvisioningRequest request = repository.findById(requestId, true)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "REQUEST_NOT_FOUND",
                        "User provisioning request was not found"));

        if (existing.isPresent()) {
            if (!existing.get().payloadHash().equals(request.payloadHash())) {
                throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                        "Idempotency-Key was already used with a different payload");
            }
            if ("{}".equals(existing.get().responseBody())) {
                throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_IN_PROGRESS",
                        "The original provisioning operation is still in progress");
            }
            return responseForViewer(
                    deserializeResponse(existing.get().responseBody()), request, operator.userId());
        }

        if ("COMPLETED".equals(request.status()) || "READY_TO_ACTIVATE".equals(request.status())) {
            UserProvisioningResponse resp = request.toResponseForViewer(operator.userId());
            repository.insertIdempotency(new IdempotencyRecord(
                    actorSubject, "USER_PROVISIONING_APPLY", normKey,
                    request.payloadHash(), serializeResponse(resp)));
            return resp;
        }

        if (!"APPROVED".equals(request.status()) && !"PARTIAL".equals(request.status())) {
            throw failure(HttpStatus.CONFLICT, "REQUEST_NOT_APPROVED",
                    "User provisioning request must be approved before apply");
        }

        if (body != null && body.payloadHash() != null
                && !request.payloadHash().equals(body.payloadHash())) {
            throw failure(HttpStatus.CONFLICT, "PAYLOAD_HASH_MISMATCH",
                    "Provided payloadHash does not match the stored request");
        }

        if (operator.userId().equals(request.initiatorUserId())) {
            throw failure(HttpStatus.FORBIDDEN, "SEPARATION_OF_DUTIES",
                    "Operator cannot apply a request they initiated");
        }
        if (request.decidedByUserId() != null
                && operator.userId().equals(request.decidedByUserId())) {
            throw failure(HttpStatus.FORBIDDEN, "SEPARATION_OF_DUTIES",
                    "Operator cannot apply a request they approved");
        }

        if (!repository.reserveIdempotency(new IdempotencyRecord(
                actorSubject, "USER_PROVISIONING_APPLY", normKey,
                request.payloadHash(), "{}"))) {
            throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_IN_PROGRESS",
                    "The provisioning operation is already being processed");
        }

        UUID partyId = executePartySaga(request, correlationId);
        UUID keycloakUserId = executeKeycloakSaga(request, partyId);
        executeIdentityMappingSaga(request, keycloakUserId, partyId);
        if (request.initialRoleVersionId() != null) {
            executeRoleAssignmentSaga(request, partyId, actorSubject);
        }

        repository.recordApplied(requestId, operator.userId(), actorSubject);
        repository.insertAudit(
                requestId, partyId, request.branchId(),
                actorSubject, operator.userId(),
                "REQUEST_APPLIED", "SUCCESS", correlationId);

        UserProvisioningRequest applied = repository.findById(requestId, false).orElseThrow();
        UserProvisioningResponse response = applied.toResponseForViewer(operator.userId());
        repository.completeIdempotency(new IdempotencyRecord(
                actorSubject, "USER_PROVISIONING_APPLY", normKey,
                request.payloadHash(), serializeResponse(response)));
        return response;
    }

    // ================================================================
    // ACTIVATE
    // ================================================================

    public UserProvisioningResponse activate(
            UUID requestId,
            UserProvisioningActivateRequest body,
            Jwt jwt,
            String idempotencyKey,
            String correlationId) {

        validateActivateRequest(body);
        String normKey = normalizeIdempotencyKey(idempotencyKey);
        String actorSubject = actorSubject(jwt);
        Operator operator = authorizationService.requireOperatorRole(jwt);

        Optional<IdempotencyRecord> existing = repository.findIdempotency(
                actorSubject, "USER_PROVISIONING_ACTIVATE", normKey);

        UserProvisioningRequest request = repository.findById(requestId, true)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "REQUEST_NOT_FOUND",
                        "User provisioning request was not found"));

        if (existing.isPresent()) {
            if (!existing.get().payloadHash().equals(request.payloadHash())) {
                throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                        "Idempotency-Key was already used with a different payload");
            }
            if ("{}".equals(existing.get().responseBody())) {
                throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_IN_PROGRESS",
                        "The original provisioning operation is still in progress");
            }
            return responseForViewer(
                    deserializeResponse(existing.get().responseBody()), request, operator.userId());
        }

        if ("COMPLETED".equals(request.status())) {
            UserProvisioningResponse resp = request.toResponseForViewer(operator.userId());
            repository.insertIdempotency(new IdempotencyRecord(
                    actorSubject, "USER_PROVISIONING_ACTIVATE", normKey,
                    request.payloadHash(), serializeResponse(resp)));
            return resp;
        }

        if (!"READY_TO_ACTIVATE".equals(request.status())) {
            throw failure(HttpStatus.CONFLICT, "REQUEST_NOT_READY",
                    "User provisioning request must be in READY_TO_ACTIVATE status");
        }

        if (operator.userId().equals(request.initiatorUserId())) {
            throw failure(HttpStatus.FORBIDDEN, "SEPARATION_OF_DUTIES",
                    "Operator cannot activate a request they initiated");
        }
        if (request.decidedByUserId() != null
                && operator.userId().equals(request.decidedByUserId())) {
            throw failure(HttpStatus.FORBIDDEN, "SEPARATION_OF_DUTIES",
                    "Operator cannot activate a request they approved");
        }

        if (request.keycloakUserId() == null) {
            throw failure(HttpStatus.CONFLICT, "KEYCLOAK_USER_MISSING",
                    "Keycloak user reference is missing; apply must complete first");
        }
        if (!repository.reserveIdempotency(new IdempotencyRecord(
                actorSubject, "USER_PROVISIONING_ACTIVATE", normKey,
                request.payloadHash(), "{}"))) {
            throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_IN_PROGRESS",
                    "The provisioning operation is already being processed");
        }
        KeycloakUserInfo userInfo = keycloakClient.inspectUser(request.keycloakUserId());
        if (userInfo.enabled()) {
            throw failure(HttpStatus.CONFLICT, "KEYCLOAK_USER_ALREADY_ENABLED",
                    "Keycloak user is already enabled");
        }
        if (!userInfo.passwordUpdateRequired()) {
            throw failure(HttpStatus.CONFLICT, "KEYCLOAK_UPDATE_PASSWORD_MISSING",
                    "Keycloak user must retain the UPDATE_PASSWORD required action");
        }

        keycloakClient.enableUser(request.keycloakUserId());

        repository.recordActivated(
                requestId, operator.userId(), actorSubject, body.activationReference());
        repository.insertAudit(
                requestId, request.partyId(), request.branchId(),
                actorSubject, operator.userId(),
                "REQUEST_ACTIVATED", "SUCCESS", correlationId);

        UserProvisioningRequest completed = repository.findById(requestId, false).orElseThrow();
        UserProvisioningResponse response = completed.toResponseForViewer(operator.userId());
        repository.completeIdempotency(new IdempotencyRecord(
                actorSubject, "USER_PROVISIONING_ACTIVATE", normKey,
                request.payloadHash(), serializeResponse(response)));
        return response;
    }

    // ================================================================
    // Saga step helpers
    // ================================================================

    private UUID executePartySaga(UserProvisioningRequest request, String correlationId) {
        if (request.partyId() != null) {
            partyClient.validateParty(request.partyId(), correlationId);
            return request.partyId();
        }
        // NEW_CUSTOMER — check if Party was already created in a previous attempt
        Optional<StepRecord> step = repository.findStep(request.requestId(), "PARTY_CREATED");
        if (step.isPresent() && "SUCCESS".equals(step.get().stepStatus())) {
            UUID partyId = UUID.fromString(step.get().externalId());
            repository.setPartyId(request.requestId(), partyId);
            return partyId;
        }
        // Create Party using the stored party data JSON
        if (request.partyDataJson() == null) {
            repository.markPartialNewTransaction(request.requestId());
            throw failure(HttpStatus.CONFLICT, "PARTY_INFO_MISSING",
                    "NEW_CUSTOMER request has no stored party data; cannot create Party");
        }
        try {
            CreateUserProvisioningRequest.PartyInfo partyInfo =
                    objectMapper.readValue(
                            request.partyDataJson(),
                            CreateUserProvisioningRequest.PartyInfo.class);
            UUID partyId = partyClient.createParty(
                    request.requestId(), request.branchId(), partyInfo, correlationId);
            repository.setPartyId(request.requestId(), partyId);
            repository.upsertStep(new StepRecord(
                    UUID.randomUUID(), request.requestId(),
                    "PARTY_CREATED", "SUCCESS", partyId.toString(), null));
            return partyId;
        } catch (JsonProcessingException ex) {
            repository.markPartialNewTransaction(request.requestId());
            throw failure(HttpStatus.CONFLICT, "PARTY_DATA_INVALID",
                    "Stored party data is invalid and cannot be deserialized");
        } catch (ProvisioningException ex) {
            repository.upsertStep(new StepRecord(
                    UUID.randomUUID(), request.requestId(),
                    "PARTY_CREATED", "FAILED", null, ex.code()));
            repository.markPartialNewTransaction(request.requestId());
            throw ex;
        }
    }

    private UUID executeKeycloakSaga(UserProvisioningRequest request, UUID partyId) {
        Optional<StepRecord> step = repository.findStep(
                request.requestId(), "KEYCLOAK_USER_CREATED");
        if (step.isPresent() && "SUCCESS".equals(step.get().stepStatus())) {
            return UUID.fromString(step.get().externalId());
        }
        if (request.keycloakUserId() != null) {
            return request.keycloakUserId();
        }
        try {
            UUID keycloakUserId = keycloakClient.createDisabledUser(new CreateKeycloakUserRequest(
                    request.username(),
                    request.email(),
                    request.firstName(),
                    request.lastName(),
                    partyId,
                    request.requestId()));
            repository.setKeycloakUserId(request.requestId(), keycloakUserId);
            repository.upsertStep(new StepRecord(
                    UUID.randomUUID(), request.requestId(),
                    "KEYCLOAK_USER_CREATED", "SUCCESS",
                    keycloakUserId.toString(), null));
            return keycloakUserId;
        } catch (ProvisioningKeycloakException ex) {
            repository.upsertStep(new StepRecord(
                    UUID.randomUUID(), request.requestId(),
                    "KEYCLOAK_USER_CREATED", "FAILED", null, ex.code()));
            repository.markPartialNewTransaction(request.requestId());
            HttpStatus status = ex.conflict() ? HttpStatus.CONFLICT : HttpStatus.SERVICE_UNAVAILABLE;
            throw failure(status, ex.code(), "Keycloak user creation failed");
        }
    }

    private void executeIdentityMappingSaga(
            UserProvisioningRequest request, UUID keycloakUserId, UUID partyId) {
        Optional<StepRecord> step = repository.findStep(
                request.requestId(), "IDENTITY_MAPPING_CREATED");
        if (step.isPresent() && "SUCCESS".equals(step.get().stepStatus())) {
            return;
        }
        try {
            UUID existingOwner = repository.ensureIdentityMapping(
                    request.targetUserId(), issuerUri, keycloakUserId.toString(), partyId);
            if (!request.targetUserId().equals(existingOwner)) {
                repository.upsertStep(new StepRecord(
                        UUID.randomUUID(), request.requestId(),
                        "IDENTITY_MAPPING_CREATED", "FAILED", null, "MAPPING_CONFLICT"));
                repository.markPartialNewTransaction(request.requestId());
                throw failure(HttpStatus.CONFLICT, "MAPPING_CONFLICT",
                        "An identity mapping already exists for this Keycloak user");
            }
            repository.upsertStep(new StepRecord(
                    UUID.randomUUID(), request.requestId(),
                    "IDENTITY_MAPPING_CREATED", "SUCCESS",
                    request.targetUserId().toString(), null));
        } catch (ProvisioningException ex) {
            throw ex;
        } catch (Exception ex) {
            repository.upsertStep(new StepRecord(
                    UUID.randomUUID(), request.requestId(),
                    "IDENTITY_MAPPING_CREATED", "FAILED", null, "MAPPING_INSERT_FAILED"));
            repository.markPartialNewTransaction(request.requestId());
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "MAPPING_INSERT_FAILED",
                    "Identity mapping insertion failed");
        }
    }

    private void executeRoleAssignmentSaga(
            UserProvisioningRequest request, UUID partyId, String assignedBy) {
        Optional<StepRecord> step = repository.findStep(request.requestId(), "ROLE_ASSIGNED");
        if (step.isPresent() && "SUCCESS".equals(step.get().stepStatus())) {
            return;
        }
        Optional<RoleVersion> rv = provisioningRepository.findAssignableRoleVersion(
                request.initialRoleVersionId());
        if (rv.isEmpty() || rv.get().permissionCount() == 0
                || rv.get().permissionCount() != rv.get().activePermissionCount()) {
            repository.upsertStep(new StepRecord(
                    UUID.randomUUID(), request.requestId(),
                    "ROLE_ASSIGNED", "SKIPPED", null, "ROLE_VERSION_NOT_ASSIGNABLE"));
            return;
        }
        try {
            repository.insertInitialRoleAssignment(
                    request.targetUserId(), request.initialRoleVersionId(), partyId, assignedBy);
            repository.upsertStep(new StepRecord(
                    UUID.randomUUID(), request.requestId(),
                    "ROLE_ASSIGNED", "SUCCESS", null, null));
        } catch (Exception ex) {
            repository.upsertStep(new StepRecord(
                    UUID.randomUUID(), request.requestId(),
                    "ROLE_ASSIGNED", "FAILED", null, "ROLE_ASSIGNMENT_FAILED"));
            repository.markPartialNewTransaction(request.requestId());
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "ROLE_ASSIGNMENT_FAILED",
                    "Role assignment failed");
        }
    }

    // ================================================================
    // Validation
    // ================================================================

    private void validateCreateRequest(CreateUserProvisioningRequest body) {
        if (body == null) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Request body is required");
        }
        if (body.requestType() == null
                || (!"NEW_CUSTOMER".equals(body.requestType())
                        && !"LINK_EXISTING_PARTY".equals(body.requestType()))) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                    "requestType must be NEW_CUSTOMER or LINK_EXISTING_PARTY");
        }
        if (body.branchId() == null) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "branchId is required");
        }
        requireText(body.username(), "username", 255);
        requireText(body.email(), "email", 320);
        requireText(body.kycReference(), "kycReference", 128);
        requireText(body.customerRequestReference(), "customerRequestReference", 128);
        if (!body.email().contains("@")) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                    "email must be a valid email address");
        }
        if ("NEW_CUSTOMER".equals(body.requestType())) {
            if (body.party() == null) {
                throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                        "party information is required for NEW_CUSTOMER");
            }
            if (!"INDIVIDUAL".equals(body.party().partyType())) {
                throw failure(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_PARTY_TYPE",
                        "Only INDIVIDUAL parties are supported in Phase 1");
            }
        }
        if (body.note() != null && body.note().length() > 500) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                    "note must be at most 500 characters");
        }
    }

    private void validateDecision(UserProvisioningDecisionRequest body) {
        if (body == null || body.decision() == null) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "decision is required");
        }
        if (!"APPROVE".equals(body.decision()) && !"REJECT".equals(body.decision())) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                    "decision must be APPROVE or REJECT");
        }
        if ("REJECT".equals(body.decision())) {
            requireText(body.reason(), "reason", 500);
        }
    }

    private void validateActivateRequest(UserProvisioningActivateRequest body) {
        if (body == null || body.activationReference() == null
                || body.activationReference().isBlank()) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                    "activationReference is required");
        }
        if (body.activationReference().length() > 128) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                    "activationReference must be at most 128 characters");
        }
    }

    // ================================================================
    // Helpers
    // ================================================================

    private void checkUsernameConflict(String username) {
        repository.findByUsername(username).ifPresent(r -> {
            throw failure(HttpStatus.CONFLICT, "USERNAME_CONFLICT",
                    "A provisioning request with this username already exists");
        });
    }

    private void checkEmailConflict(String email) {
        repository.findByEmail(email).ifPresent(r -> {
            throw failure(HttpStatus.CONFLICT, "EMAIL_CONFLICT",
                    "A provisioning request with this email already exists");
        });
    }

    private void checkCustomerRefConflict(String ref) {
        repository.findByCustomerRequestReference(ref).ifPresent(r -> {
            throw failure(HttpStatus.CONFLICT, "CUSTOMER_REF_CONFLICT",
                    "A provisioning request with this customerRequestReference already exists");
        });
    }

    private void requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", field + " is required");
        }
        if (value.trim().length() > maxLength) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                    field + " must be at most " + maxLength + " characters");
        }
    }

    private String normalizeIdempotencyKey(String key) {
        if (key == null || key.isBlank() || key.trim().length() > 128) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key is required and must be at most 128 characters");
        }
        return key.trim();
    }

    private String actorSubject(Jwt jwt) {
        return jwt.getIssuer() + "\n" + jwt.getSubject();
    }

    private boolean hasClientRole(Jwt jwt, String role) {
        Object resourceAccess = jwt.getClaims().get("resource_access");
        if (resourceAccess instanceof java.util.Map<?, ?> resources) {
            Object client = resources.get(securityProperties.cliClientId());
            if (client instanceof java.util.Map<?, ?> clientMap) {
                Object roles = clientMap.get("roles");
                if (roles instanceof java.util.Collection<?> roleList) {
                    return roleList.contains(role);
                }
            }
        }
        return false;
    }

    private String payloadHash(Object body) {
        try {
            byte[] canonical = objectMapper.writeValueAsBytes(body);
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(canonical));
        } catch (JsonProcessingException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Cannot hash payload", ex);
        }
    }

    private String serializeResponse(UserProvisioningResponse response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialize response for idempotency store", ex);
        }
    }

    private UserProvisioningResponse deserializeResponse(String json) {
        try {
            return objectMapper.readValue(json, UserProvisioningResponse.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot deserialize idempotency response", ex);
        }
    }

    private UserProvisioningResponse responseForViewer(
            UserProvisioningResponse response,
            UserProvisioningRequest request,
            UUID viewerUserId) {
        return request.initiatorUserId() != null
                        && request.initiatorUserId().equals(viewerUserId)
                ? response
                : response.withMaskedUsername();
    }

    private ProvisioningException failure(HttpStatus status, String code, String message) {
        return new ProvisioningException(status, code, message);
    }

    private String partyDataJson(CreateUserProvisioningRequest body) {
        if (body.party() == null) return null;
        try {
            return objectMapper.writeValueAsString(body.party());
        } catch (JsonProcessingException ex) {
            return null;
        }
    }
}
