package com.banking.platform.identityprovisioner.application;

import com.banking.platform.identityprovisioner.application.port.out.AccountSeedClient;
import com.banking.platform.identityprovisioner.application.port.out.KeycloakAdminClient;
import com.banking.platform.identityprovisioner.application.port.out.PartySeedClient;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.StoredRequest;
import com.banking.platform.identityprovisioner.application.port.out.RetailSeedStore;
import com.banking.platform.identityprovisioner.application.port.out.RetailSeedStore.RetailSeedRun;
import com.banking.platform.identityprovisioner.config.ProvisionerRetailSeedProperties;
import com.banking.platform.identityprovisioner.domain.ProvisioningCommand;
import com.banking.platform.identityprovisioner.domain.ProvisioningResponse;
import com.banking.platform.identityprovisioner.domain.RetailSeedPrepareRequest;
import com.banking.platform.identityprovisioner.domain.RetailSeedResponse;
import com.banking.platform.identityprovisioner.integration.SeedIntegrationException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
@ConditionalOnProperty(prefix = "provisioner.retail-seed", name = "enabled", havingValue = "true")
public class RetailSeedService {
    private static final String SEED_CODE = "DEMO-CUST-001";
    private static final UUID RETAIL_ROLE_VERSION =
            UUID.fromString("10000000-0000-4000-8000-000000000001");
    private final RetailSeedStore store;
    private final ProvisioningRepository provisioningRepository;
    private final ProvisioningService provisioningService;
    private final RetailSeedAuditService auditService;
    private final PartySeedClient partySeedClient;
    private final AccountSeedClient accountSeedClient;
    private final KeycloakAdminClient keycloakAdminClient;
    private final ProvisionerRetailSeedProperties properties;

    public RetailSeedService(
            RetailSeedStore store,
            ProvisioningRepository provisioningRepository,
            ProvisioningService provisioningService,
            RetailSeedAuditService auditService,
            PartySeedClient partySeedClient,
            AccountSeedClient accountSeedClient,
            KeycloakAdminClient keycloakAdminClient,
            ProvisionerRetailSeedProperties properties) {
        this.store = store;
        this.provisioningRepository = provisioningRepository;
        this.provisioningService = provisioningService;
        this.auditService = auditService;
        this.partySeedClient = partySeedClient;
        this.accountSeedClient = accountSeedClient;
        this.keycloakAdminClient = keycloakAdminClient;
        this.properties = properties;
    }

    public RetailSeedResponse prepare(
            RetailSeedPrepareRequest request, Jwt actor, String idempotencyKey, String correlationId) {
        requireActiveOperator(actor);
        validatePrepareRequest(request);
        String key = normalizeIdempotencyKey(idempotencyKey);
        String actorSubject = actorSubject(actor);
        String payloadHash = preparePayloadHash(request);
        RetailSeedRun run = store.createOrLoad(
                UUID.randomUUID(), actorSubject, key, payloadHash,
                request.reason().trim(), request.ticketReference().trim());
        if (!run.payloadHash().equals(payloadHash)) {
            throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                    "Idempotency-Key was already used with a different seed request");
        }
        if ("COMPLETED".equals(run.status())) {
            return response(run);
        }
        store.setStatus(run.runId(), "PREPARING", null);
        try {
            run = prepareStages(run, actor, correlationId);
            return response(run);
        } catch (RetailSeedStateConflictException exception) {
            return fail(run, actorSubject, correlationId, "RETAIL_SEED_STATE_CONFLICT",
                    HttpStatus.CONFLICT);
        } catch (SeedIntegrationException exception) {
            return fail(run, actorSubject, correlationId, exception.code(),
                    exception.conflict() ? HttpStatus.CONFLICT : HttpStatus.SERVICE_UNAVAILABLE);
        } catch (ProvisioningException exception) {
            return fail(run, actorSubject, correlationId, exception.code(), exception.status());
        }
    }

    public RetailSeedResponse get(UUID runId, Jwt actor) {
        requireActiveOperator(actor);
        return store.find(runId)
                .map(this::response)
                .orElseThrow(() -> failure(
                        HttpStatus.NOT_FOUND, "RETAIL_SEED_NOT_FOUND", "Retail seed run was not found"));
    }

    public RetailSeedResponse complete(UUID runId, Jwt actor, String correlationId) {
        requireActiveOperator(actor);
        RetailSeedRun run = store.find(runId)
                .orElseThrow(() -> failure(
                        HttpStatus.NOT_FOUND, "RETAIL_SEED_NOT_FOUND", "Retail seed run was not found"));
        if ("COMPLETED".equals(run.status())) {
            return response(run);
        }
        if (run.partyId() == null || run.keycloakUserId() == null || run.accountId() == null
                || run.roleRequestId() == null) {
            throw failure(HttpStatus.CONFLICT, "RETAIL_SEED_INCOMPLETE",
                    "Prepare must finish before the seed can be completed");
        }
        String actorSubject = actorSubject(actor);
        try {
            verifyOwnerRecords(run, correlationId, true);
            verifyRoleAssignment(run);
            store.setStatus(runId, "READY_TO_COMPLETE", null);
            RetailSeedStore.RetailSeedRun current = store.find(runId).orElseThrow();
            keycloakAdminClient.enableUser(current.keycloakUserId());
            KeycloakAdminClient.KeycloakSeedUser enabledUser =
                    keycloakAdminClient.inspectUser(current.keycloakUserId());
            if (!enabledUser.enabled() || !enabledUser.passwordUpdateRequired()
                    || !run.partyId().equals(enabledUser.partyId())
                    || !SEED_CODE.equals(enabledUser.seedCode())) {
                throw failure(HttpStatus.CONFLICT, "KEYCLOAK_USER_NOT_READY",
                        "Keycloak user must be enabled with UPDATE_PASSWORD still required");
            }
            RetailSeedRun completed = auditService.markStatusAndAudit(
                    run, "COMPLETED", null, actorSubject,
                    "RETAIL_SEED:COMPLETE", "SUCCESS", correlationId, "COMPLETED");
            return response(completed);
        } catch (SeedIntegrationException exception) {
            return fail(run, actorSubject, correlationId, exception.code(),
                    exception.conflict() ? HttpStatus.CONFLICT : HttpStatus.SERVICE_UNAVAILABLE);
        } catch (RetailSeedStateConflictException exception) {
            return fail(run, actorSubject, correlationId, "RETAIL_SEED_STATE_CONFLICT",
                    HttpStatus.CONFLICT);
        } catch (ProvisioningException exception) {
            return fail(run, actorSubject, correlationId, exception.code(), exception.status());
        }
    }

    public AccountSeedClient.AccountSeedResult createSecondaryAccount(
            UUID runId, Jwt actor, String correlationId) {
        requireActiveOperator(actor);
        RetailSeedRun run = store.find(runId)
                .orElseThrow(() -> failure(
                        HttpStatus.NOT_FOUND, "RETAIL_SEED_NOT_FOUND", "Retail seed run was not found"));
        if (!"COMPLETED".equals(run.status()) || !SEED_CODE.equals(run.seedCode())
                || run.partyId() == null || run.accountId() == null) {
            throw failure(HttpStatus.CONFLICT, "RETAIL_SEED_NOT_COMPLETED",
                    "The secondary test account requires a completed fixed Retail seed");
        }

        try {
            verifyOwnerRecords(run, correlationId, false);
            verifyRoleAssignment(run);
            AccountSeedClient.AccountSeedResult account =
                    accountSeedClient.ensureSecondaryAccount(
                            run.partyId(), stageKey(run, "secondary-account"), correlationId);
            if (account == null || account.accountId() == null
                    || !run.partyId().equals(account.partyId())
                    || !"DEMO-ACC-CUST-002".equals(account.accountNumber())
                    || !"PAYMENT".equals(account.accountType())
                    || !"VND".equals(account.currency())
                    || !"ACTIVE".equals(account.status())) {
                auditService.record(run, actorSubject(actor), "RETAIL_SEED:SECONDARY_ACCOUNT",
                        "FAILED", correlationId, "ACCOUNT_SEED_MISMATCH");
                throw failure(HttpStatus.CONFLICT, "ACCOUNT_SEED_MISMATCH",
                        "Account owner record does not match the fixed secondary test account");
            }
            auditService.record(run, actorSubject(actor), "RETAIL_SEED:SECONDARY_ACCOUNT",
                    "SUCCESS", correlationId, "ACCOUNT_CREATED");
            return account;
        } catch (SeedIntegrationException exception) {
            auditService.record(run, actorSubject(actor), "RETAIL_SEED:SECONDARY_ACCOUNT",
                    exception.conflict() ? "CONFLICT" : "FAILED", correlationId, exception.code());
            throw failure(
                    exception.conflict() ? HttpStatus.CONFLICT : HttpStatus.SERVICE_UNAVAILABLE,
                    exception.code(), "The secondary test account could not be verified");
        }
    }

    private static final Logger log = LoggerFactory.getLogger(RetailSeedService.class);

    private RetailSeedRun prepareStages(
            RetailSeedRun original, Jwt actor, String correlationId) {
        RetailSeedRun run = store.find(original.runId()).orElseThrow();
        PartySeedClient.PartySeedResult party = run.partyId() == null
                ? partySeedClient.ensureParty(stageKey(run, "party"), correlationId)
                : partySeedClient.inspectParty(run.partyId(), correlationId);
        if (!"INDIVIDUAL".equals(party.partyType()) || !"ACTIVE".equals(party.status())) {
            throw failure(HttpStatus.UNPROCESSABLE_ENTITY, "PARTY_SEED_NOT_ELIGIBLE",
                    "Retail seed requires an ACTIVE INDIVIDUAL Party");
        }
        if (party.partyId() == null) {
            throw failure(HttpStatus.CONFLICT, "PARTY_SEED_INVALID_RESPONSE",
                    "Party owner service returned an invalid seed reference");
        }
        store.setParty(run.runId(), party.partyId());
        run = store.find(run.runId()).orElseThrow();

        KeycloakAdminClient.KeycloakSeedUser user =
                keycloakAdminClient.ensureDisabledUser(run.partyId());
        if (user.keycloakUserId() == null || user.enabled()
                || !run.partyId().equals(user.partyId())
                || !"DEMO-CUST-001".equals(user.seedCode())
                || !"demo-customer-01".equals(user.username())
                || !"demo-customer-01@example.test".equals(user.email())) {
            throw failure(HttpStatus.CONFLICT, "KEYCLOAK_SEED_USER_MISMATCH",
                    "Keycloak user does not match the fixed disabled Retail seed");
        }
        store.setKeycloakUser(run.runId(), user.keycloakUserId());
        store.ensureIdentityMapping(
                run.identityUserId(), properties.issuerUri(),
                user.keycloakUserId().toString(), run.partyId());

        AccountSeedClient.AccountSeedResult account = accountSeedClient.ensureAccount(
                run.partyId(), stageKey(run, "account"), correlationId);
        if (account.accountId() == null || !run.partyId().equals(account.partyId())
                || !"DEMO-ACC-CUST-001".equals(account.accountNumber())
                || !"PAYMENT".equals(account.accountType())
                || !"VND".equals(account.currency()) || !"ACTIVE".equals(account.status())) {
            throw failure(HttpStatus.CONFLICT, "ACCOUNT_SEED_MISMATCH",
                    "Account owner record does not match the approved seed");
        }
        store.setAccount(run.runId(), account.accountId());
        run = store.find(run.runId()).orElseThrow();

        ProvisioningCommand command = new ProvisioningCommand(
                "ASSIGN_ROLE",
                run.identityUserId(),
                RETAIL_ROLE_VERSION,
                "SELF",
                run.partyId().toString(),
                run.createdAt(),
                null,
                null,
                run.reason(),
                run.ticketReference());
        ProvisioningResponse roleRequest = provisioningService.submit(
                command,
                actor,
                stageKey(run, "role-assignment"),
                correlationId);
        if (!"ASSIGN_ROLE".equals(roleRequest.action())
                || !run.identityUserId().equals(roleRequest.targetUserId())) {
            throw failure(HttpStatus.CONFLICT, "ROLE_REQUEST_MISMATCH",
                    "Stored role request does not match the Retail seed");
        }
        String status = "COMPLETED".equals(roleRequest.status())
                ? "READY_TO_COMPLETE" : "PENDING_ROLE_ASSIGNMENT";
        store.setRoleRequest(run.runId(), roleRequest.requestId(), roleRequest.payloadHash(), status);
        RetailSeedRun prepared = store.find(run.runId()).orElseThrow();
        auditService.record(prepared, actorSubject(actor), "RETAIL_SEED:PREPARE", "SUCCESS",
                correlationId, prepared.status());
        return prepared;
    }

    private KeycloakAdminClient.KeycloakSeedUser verifyOwnerRecords(
            RetailSeedRun run, String correlationId, boolean requirePasswordUpdate) {
        PartySeedClient.PartySeedResult party =
                partySeedClient.inspectParty(run.partyId(), correlationId);
        log.info("""
            [RETAIL-SEED] Checking Party owner record:
            runId={}
            correlationId={}
            expectedPartyId={}
            actualPartyId={}
            partyType={}
            status={}
            """,
            run.runId(),
            correlationId,
            run.partyId(),
            party.partyId(),
            party.partyType(),
            party.status());
        if (!run.partyId().equals(party.partyId())
                || !"INDIVIDUAL".equals(party.partyType()) || !"ACTIVE".equals(party.status())) {
            throw failure(HttpStatus.CONFLICT, "PARTY_SEED_MISMATCH",
                    "Party owner record does not match the stored seed");
        }
        AccountSeedClient.AccountSeedResult account = accountSeedClient.ensureAccount(
                run.partyId(), stageKey(run, "account"), correlationId);
        if (!run.accountId().equals(account.accountId())
                || !run.partyId().equals(account.partyId())
                || !"DEMO-ACC-CUST-001".equals(account.accountNumber())
                || !"PAYMENT".equals(account.accountType())
                || !"VND".equals(account.currency())
                || !"ACTIVE".equals(account.status())) {
            throw failure(HttpStatus.CONFLICT, "ACCOUNT_SEED_MISMATCH",
                    "Account owner record does not match the approved seed");
        }
        store.ensureIdentityMapping(
                run.identityUserId(), properties.issuerUri(),
                run.keycloakUserId().toString(), run.partyId());
        KeycloakAdminClient.KeycloakSeedUser user = keycloakAdminClient.inspectUser(run.keycloakUserId());
        if (!run.partyId().equals(user.partyId()) || !SEED_CODE.equals(user.seedCode())
                || !"demo-customer-01".equals(user.username())
                || !"demo-customer-01@example.test".equals(user.email())
                || (requirePasswordUpdate && !user.passwordUpdateRequired())) {
            throw failure(HttpStatus.CONFLICT, "KEYCLOAK_USER_NOT_READY",
                    "Keycloak user must retain the required UPDATE_PASSWORD action");
        }
        return user;
    }

    private void verifyRoleAssignment(RetailSeedRun run) {
        StoredRequest request = provisioningRepository.findRequest(run.roleRequestId(), false)
                .orElseThrow(() -> failure(HttpStatus.CONFLICT, "ROLE_REQUEST_MISSING",
                        "Retail seed role request was not found"));
        if (!"ASSIGN_ROLE".equals(request.action())
                || !run.identityUserId().equals(request.targetUserId())
                || !"COMPLETED".equals(request.status())
                || !run.rolePayloadHash().equals(request.payloadHash())
                || !store.hasActiveRetailAssignment(
                        run.identityUserId(), run.partyId(), RETAIL_ROLE_VERSION)) {
            throw failure(HttpStatus.CONFLICT, "ROLE_ASSIGNMENT_NOT_APPLIED",
                    "A distinct approver must approve and apply the Retail role request first");
        }
    }

    private RetailSeedResponse fail(
            RetailSeedRun run, String actorSubject, String correlationId,
            String code, HttpStatus status) {
        auditService.markStatusAndAudit(
                run, "PARTIAL", code, actorSubject,
                "RETAIL_SEED:PARTIAL", "PARTIAL", correlationId, code);
        throw failure(status, code, "Retail seed is partial; retry or inspect using the same run and idempotency key");
    }

    private void requireActiveOperator(Jwt actor) {
        provisioningRepository.findActiveOperator(actor.getIssuer().toString(), actor.getSubject())
                .orElseThrow(() -> failure(
                        HttpStatus.FORBIDDEN, "IDENTITY_NOT_ACTIVE",
                        "Operator must have an active Identity mapping"));
    }

    private void validatePrepareRequest(RetailSeedPrepareRequest request) {
        if (request == null || request.reason() == null || request.reason().isBlank()
                || request.reason().trim().length() > 1024
                || request.ticketReference() == null || request.ticketReference().isBlank()
                || request.ticketReference().trim().length() > 1024) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                    "reason and ticketReference are required and must be at most 1024 characters");
        }
    }

    private String normalizeIdempotencyKey(String key) {
        if (key == null || key.isBlank() || key.trim().length() > 128) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key is required and must be at most 128 characters");
        }
        return key.trim();
    }

    private String preparePayloadHash(RetailSeedPrepareRequest request) {
        String canonical = String.join("\n", SEED_CODE,
                request.reason().trim(), request.ticketReference().trim());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private String stageKey(RetailSeedRun run, String stage) {
        return "retail-seed:" + run.runId() + ":" + stage;
    }

    private String actorSubject(Jwt actor) {
        return actor.getIssuer() + "\n" + actor.getSubject();
    }

    private RetailSeedResponse response(RetailSeedRun run) {
        return new RetailSeedResponse(
                run.runId(), run.seedCode(), run.status(), run.partyId(),
                run.identityUserId(), run.keycloakUserId(), run.accountId(),
                run.roleRequestId(), run.rolePayloadHash(), run.lastErrorCode(), run.updatedAt());
    }

    private ProvisioningException failure(HttpStatus status, String code, String message) {
        return new ProvisioningException(status, code, message);
    }
}
