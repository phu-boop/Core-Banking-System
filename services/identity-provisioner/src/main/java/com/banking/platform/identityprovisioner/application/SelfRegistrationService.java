package com.banking.platform.identityprovisioner.application;

import com.banking.platform.error.contract.ErrorCodes;
import com.banking.platform.identityprovisioner.application.port.out.RegistrationOtpPublisher;
import com.banking.platform.identityprovisioner.application.port.out.SelfRegistrationRepository;
import com.banking.platform.identityprovisioner.application.port.out.SelfRegistrationRepository.OtpData;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient.CreateKeycloakUserRequest;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningPartyClient;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningRepository;
import com.banking.platform.identityprovisioner.config.SelfRegistrationProperties;
import com.banking.platform.identityprovisioner.domain.CreateUserProvisioningRequest;
import com.banking.platform.identityprovisioner.domain.OtpVerificationRequest;
import com.banking.platform.identityprovisioner.domain.OtpVerificationResponse;
import com.banking.platform.identityprovisioner.domain.RegistrationStatusResponse;
import com.banking.platform.identityprovisioner.domain.ResendOtpResponse;
import com.banking.platform.identityprovisioner.domain.SelfRegistrationRequest;
import com.banking.platform.identityprovisioner.domain.SelfRegistrationResponse;
import com.banking.platform.identityprovisioner.domain.UserProvisioningRequest;
import com.banking.platform.identityprovisioner.integration.KafkaRegistrationOtpPublisher;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SelfRegistrationService {

    private static final Logger log = LoggerFactory.getLogger(SelfRegistrationService.class);

    // NOTE: 6-digit OTP chosen for UX balance on mobile.
    // OWASP MFA Cheat Sheet RECOMMENDS 8+ digits when usability allows.
    // This decision is documented as an accepted trade-off (Q2 in the OTP lifecycle spec).
    static final UUID SYSTEM_USER_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    static final String SYSTEM_ACTOR = "system/self-registration";
    private static final int OTP_DIGITS = 6;
    private static final int MAX_OTP_ATTEMPTS = 5;

    private final UserProvisioningRepository repository;
    private final SelfRegistrationRepository selfRegRepository;
    private final UserProvisioningKeycloakClient keycloakClient;
    private final UserProvisioningPartyClient partyClient;
    private final RegistrationOtpPublisher otpPublisher;
    private final ObjectMapper objectMapper;
    private final SelfRegistrationProperties props;
    private final String issuerUri;


    private static final SecureRandom OTP_RANDOM = new SecureRandom();


    public SelfRegistrationService(
            UserProvisioningRepository repository,
            SelfRegistrationRepository selfRegRepository,
            UserProvisioningKeycloakClient keycloakClient,
            UserProvisioningPartyClient partyClient,
            RegistrationOtpPublisher otpPublisher,
            ObjectMapper objectMapper,
            SelfRegistrationProperties props,
            @Value("${provisioner.security.issuer-uri}") String issuerUri) {
        this.repository = repository;
        this.selfRegRepository = selfRegRepository;
        this.keycloakClient = keycloakClient;
        this.partyClient = partyClient;
        this.otpPublisher = otpPublisher;
        this.objectMapper = objectMapper;
        this.props = props;
        this.issuerUri = issuerUri;
    }

    // ================================================================
    // REGISTER
    // ================================================================

    @Transactional
    public SelfRegistrationResponse register(SelfRegistrationRequest body, String ipAddress,
                                              String idempotencyKey, String correlationId) {
        // Lazy reaper — frees username/email from expired rows before uniqueness check
        selfRegRepository.expireOverdueSelfRegistrations();

        validateRegistrationRequest(body);
        requireDefaultBranchId();

        String normKey = normalizeIdempotencyKey(idempotencyKey);
        String payloadHash = payloadHash(body);

        // Idempotency check (current tx)
        var existing = selfRegRepository.findIdempotency(ipAddress, "SELF_REGISTRATION", normKey);
        if (existing.isPresent()) {
            if (!existing.get().payloadHash().equals(payloadHash)) {
                throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                        "Idempotency-Key was already used with a different payload");
            }
            return deserializeSelfRegResponse(existing.get().responseBody());
        }

        // Rate-limit counters — REQUIRES_NEW so budget is consumed even if this tx rolls back
        String emailKey = body.email().toLowerCase();
        selfRegRepository.recordRateLimitV2RequiresNew("REGISTER_IP", ipAddress,
                props.rateLimit().windowSeconds());
        selfRegRepository.recordRateLimitV2RequiresNew("REGISTER_EMAIL", emailKey,
                props.rateLimit().windowSeconds());

        int ipCount = selfRegRepository.countRateLimitV2("REGISTER_IP", ipAddress,
                props.rateLimit().windowSeconds());
        if (ipCount > props.rateLimit().registerMaxPerIp()) {
            throw failure(HttpStatus.TOO_MANY_REQUESTS, ErrorCodes.RATE_LIMITED,
                    "Too many registration attempts from this address. Please try again later.");
        }
        int emailCount = selfRegRepository.countRateLimitV2("REGISTER_EMAIL", emailKey,
                props.rateLimit().windowSeconds());
        if (emailCount > props.rateLimit().registerMaxPerEmail()) {
            throw failure(HttpStatus.TOO_MANY_REQUESTS, ErrorCodes.RATE_LIMITED,
                    "Too many registration attempts for this email. Please try again later.");
        }

        UUID branchId = UUID.fromString(props.defaultBranchId());
        UUID requestId = UUID.randomUUID();
        UUID targetUserId = UUID.randomUUID();

        String partyDataJson = null;
        if ("NEW_CUSTOMER".equals(body.requestType())) {
            partyDataJson = buildPartyDataJson(body);
        }

        String otpCode = generateOtp();
        String salt = UUID.randomUUID().toString().replace("-", "");
        String otpHash = hashOtp(salt, otpCode);
        Instant otpExpiresAt = Instant.now().plusSeconds(props.otpTtlMinutes() * 60L);
        Instant registrationExpiresAt = Instant.now().plusSeconds(
                props.registrationExpiryMinutes() * 60L);

        // Build request row
        Instant now = Instant.now();
        UserProvisioningRequest request = new UserProvisioningRequest(
                requestId, "SELF_REGISTRATION", "PENDING_OTP_VERIFICATION",
                branchId, "LINK_EXISTING_PARTY".equals(body.requestType())
                        ? parseUuidOrNull(body.partyId()) : null,
                targetUserId, null,
                body.username(), body.email(),
                body.firstName(), body.lastName(),
                "SELF_REGISTRATION_PENDING_REVIEW",
                requestId.toString(),
                null, body.note(), partyDataJson,
                SYSTEM_USER_ID, SYSTEM_ACTOR,
                null, null, null, null, null,
                null, null, null,
                null, null, null, null,
                payloadHash, correlationId,
                now, now);

        try {
            repository.insert(request);
        } catch (DataIntegrityViolationException e) {
            // Unique index violation — username or email already reserved by an existing row
            throw failure(HttpStatus.CONFLICT, ErrorCodes.REGISTRATION_DUPLICATE,
                    "Username or email is already registered");
        }

        selfRegRepository.storeOtp(requestId, otpHash, salt, otpExpiresAt);

        // Write audit
        repository.insertAudit(requestId, null, branchId, SYSTEM_ACTOR, SYSTEM_USER_ID,
                "SELF_REGISTRATION_CREATED", "SUCCESS", correlationId);

        // Build response before idempotency to have it available
        SelfRegistrationResponse response = new SelfRegistrationResponse(
                requestId, "PENDING_OTP_VERIFICATION",
                maskEmail(body.email()), otpExpiresAt, registrationExpiresAt);

        // Idempotency record — REQUIRES_NEW so it persists even if outer tx rolls back
        selfRegRepository.insertIdempotencyRequiresNew(ipAddress, "SELF_REGISTRATION", normKey,
                payloadHash, serializeSelfRegResponse(response));

        // Encrypt OTP and enqueue outbox row (inside current tx — outbox is durable)
        String otpCipher = encryptOtp(otpCode);
        String keyId = currentKeyId();
        otpPublisher.enqueueOtpEvent(requestId, body.email(), otpCipher, keyId,
                otpExpiresAt, correlationId);

        return response;
    }

    // ================================================================
    // VERIFY OTP
    // ================================================================

    // Deliberately non-transactional: holding a DB transaction/row lock across
    // markOtpRedeemed + outbound Party/Keycloak calls + REQUIRES_NEW
    // markPartialNewTransaction causes self-deadlocks on user_provisioning_request.
    // Each repository update commits immediately; concurrency is guarded by the
    // atomic UPDATE ... RETURNING in incrementAndGetOtpAttemptCount and the
    // atomic UPDATE ... WHERE otp_redeemed_at IS NULL in markOtpRedeemed.
    public OtpVerificationResponse verifyOtp(UUID requestId, OtpVerificationRequest body,
                                              String idempotencyKey, String correlationId) {
        if (body == null || body.otpCode() == null || body.otpCode().isBlank()
                || !body.otpCode().matches("\\d{" + OTP_DIGITS + "}")) {
            throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.OTP_INVALID,
                    "OTP must be a " + OTP_DIGITS + "-digit number");
        }
        String normKey = normalizeIdempotencyKey(idempotencyKey);

        // Idempotency
        var existing = selfRegRepository.findIdempotency(
                requestId.toString(), "SELF_REGISTRATION_VERIFY", normKey);
        if (existing.isPresent()) {
            if (!existing.get().payloadHash().equals(payloadHash(body))) {
                throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                        "Idempotency-Key was already used with a different OTP payload");
            }
            return deserializeOtpResponse(existing.get().responseBody());
        }

        // No FOR UPDATE here — incrementAndGetOtpAttemptCount and markPartialNewTransaction
        // use REQUIRES_NEW which would self-deadlock against a row lock held by this transaction.
        // Concurrency is guarded by the atomic UPDATE ... WHERE otp_redeemed_at IS NULL in
        // markOtpRedeemed and the atomic UPDATE ... RETURNING in incrementAndGetOtpAttemptCount.
        UserProvisioningRequest req = repository.findById(requestId, false)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND,
                        "Registration request not found"));

        // Status gate
        if (!List.of("PENDING_OTP_VERIFICATION", "PARTIAL", "READY_TO_ACTIVATE")
                .contains(req.status())) {
            if ("COMPLETED".equals(req.status())) {
                // Replay only when the stored key matches — otherwise 409 (closes F-10)
                var completed = selfRegRepository.findIdempotency(
                        requestId.toString(), "SELF_REGISTRATION_VERIFY", normKey);
                if (completed.isPresent()) {
                    return deserializeOtpResponse(completed.get().responseBody());
                }
                throw failure(HttpStatus.CONFLICT, ErrorCodes.REGISTRATION_STATUS_INVALID,
                        "Registration is already completed");
            }
            throw failure(HttpStatus.CONFLICT, ErrorCodes.REGISTRATION_STATUS_INVALID,
                    "Registration cannot be verified in its current state");
        }

        var otpData = selfRegRepository.findOtpData(requestId)
                .orElseThrow(() -> failure(HttpStatus.CONFLICT, ErrorCodes.OTP_EXPIRED,
                        "OTP not found or already redeemed"));

        // Fresh verification path
        if (otpData.redeemedAt() == null) {
            // Expiry
            if (otpData.expiresAt().isBefore(Instant.now())) {
                repository.updateStatus(requestId, "REJECTED");
                selfRegRepository.updateOtpStatus(requestId, "EXPIRED");
                repository.insertAudit(requestId, null, req.branchId(), SYSTEM_ACTOR,
                        SYSTEM_USER_ID, "SELF_REGISTRATION_REJECTED", "FAILED", correlationId);
                throw failure(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCodes.OTP_EXPIRED,
                        "OTP has expired. Please start a new registration.");
            }

            // Atomic attempt increment (UPDATE … RETURNING, no separate SELECT)
            int attemptCount = selfRegRepository.incrementAndGetOtpAttemptCount(requestId);
            if (attemptCount > MAX_OTP_ATTEMPTS) {
                repository.updateStatus(requestId, "REJECTED");
                selfRegRepository.updateOtpStatus(requestId, "LOCKED");
                repository.insertAudit(requestId, null, req.branchId(), SYSTEM_ACTOR,
                        SYSTEM_USER_ID, "SELF_REGISTRATION_REJECTED", "FAILED", correlationId);
                throw failure(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCodes.OTP_MAX_ATTEMPTS,
                        "Too many incorrect OTP attempts. Registration has been rejected.");
            }

            // Constant-time compare (closed F-03)
            String computedHash = hashOtp(otpData.salt(), body.otpCode());
            if (!MessageDigest.isEqual(
                    computedHash.getBytes(StandardCharsets.UTF_8),
                    otpData.otpCodeHash().getBytes(StandardCharsets.UTF_8))) {
                // Do NOT reveal remaining attempts (concurrent count is unreliable)
                throw failure(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCodes.OTP_INVALID,
                        "Invalid OTP code.");
            }

            // Redeem once — concurrent verify that also passed the hash check loses here
            if (!selfRegRepository.markOtpRedeemed(requestId)) {
                throw failure(HttpStatus.CONFLICT, ErrorCodes.OTP_EXPIRED,
                        "OTP was already redeemed.");
            }

            repository.insertAudit(requestId, null, req.branchId(), SYSTEM_ACTOR,
                    SYSTEM_USER_ID, "OTP_VERIFIED", "SUCCESS", correlationId);
        }
        // If redeemedAt != null: resume path — OTP already accepted; re-run saga steps

        // Run apply saga
        runApplySaga(req, correlationId);

        // Activate and trigger password setup email (fail-open)
        boolean passwordSetupEmailSent = activateUser(req, correlationId);

        OtpVerificationResponse response = new OtpVerificationResponse(
                requestId, "COMPLETED", req.username(), maskEmail(req.email()),
                passwordSetupEmailSent);

        selfRegRepository.insertIdempotency(requestId.toString(),
                "SELF_REGISTRATION_VERIFY", normKey, payloadHash(body),
                serializeOtpResponse(response));

        return response;
    }

    // ================================================================
    // RESEND OTP
    // ================================================================

    @Transactional
    public ResendOtpResponse resendOtp(UUID requestId, String ipAddress,
                                        String idempotencyKey, String correlationId) {
        // Lazy reaper
        selfRegRepository.expireOverdueSelfRegistrations();

        String normKey = normalizeIdempotencyKey(idempotencyKey);

        var existing = selfRegRepository.findIdempotency(
                requestId.toString(), "SELF_REGISTRATION_RESEND", normKey);
        if (existing.isPresent()) {
            return deserializeResendResponse(existing.get().responseBody());
        }

        // Row lock
        UserProvisioningRequest req = repository.findById(requestId, true)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND,
                        "Registration request not found"));

        // Only resend when pending OTP
        if (!"PENDING_OTP_VERIFICATION".equals(req.status())) {
            if ("EXPIRED".equals(req.status()) || "REJECTED".equals(req.status())) {
                throw failure(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCodes.REGISTRATION_EXPIRED,
                        "Registration has expired. Please start a new registration.");
            }
            throw failure(HttpStatus.CONFLICT, ErrorCodes.REGISTRATION_STATUS_INVALID,
                    "OTP cannot be resent in the current registration state.");
        }

        // Check registration not expired
        var otpData = selfRegRepository.findOtpData(requestId).orElse(null);
        // Load resent_count + resent_at via raw query (supplementary fields)
        ResendStats resendStats = loadResendStats(requestId);

        // Cooldown
        Instant lastActivity = resendStats.resentAt() != null
                ? resendStats.resentAt()
                : req.createdAt();
        Instant cooldownEnd = lastActivity.plusSeconds(props.resend().cooldownSeconds());
        if (Instant.now().isBefore(cooldownEnd)) {
            throw failure(HttpStatus.TOO_MANY_REQUESTS, ErrorCodes.RESEND_COOLDOWN,
                    "Please wait before requesting another OTP.");
        }

        // Resend cap
        if (resendStats.resentCount() >= props.resend().max()) {
            throw failure(HttpStatus.TOO_MANY_REQUESTS, ErrorCodes.RESEND_LIMIT_EXCEEDED,
                    "Maximum resend attempts reached.");
        }

        // Rate limit — REQUIRES_NEW
        String emailKey = req.email().toLowerCase();
        selfRegRepository.recordRateLimitV2RequiresNew("RESEND_IP", ipAddress,
                props.rateLimit().windowSeconds());
        int resendIpCount = selfRegRepository.countRateLimitV2("RESEND_IP", ipAddress,
                props.rateLimit().windowSeconds());
        if (resendIpCount > props.rateLimit().resendMaxPerIp()) {
            throw failure(HttpStatus.TOO_MANY_REQUESTS, ErrorCodes.RATE_LIMITED,
                    "Too many resend attempts from this address.");
        }

        // Generate new OTP — supersedes old one
        String otpCode = generateOtp();
        String salt = UUID.randomUUID().toString().replace("-", "");
        String newOtpHash = hashOtp(salt, otpCode);
        Instant newOtpExpiresAt = Instant.now().plusSeconds(props.otpTtlMinutes() * 60L);
        Instant resentAt = Instant.now();

        selfRegRepository.storeResendOtp(requestId, newOtpHash, salt, newOtpExpiresAt, resentAt);

        int remaining = props.resend().max() - (resendStats.resentCount() + 1);
        Instant nextCooldownEnd = resentAt.plusSeconds(props.resend().cooldownSeconds());

        // Audit
        repository.insertAudit(requestId, null, req.branchId(), SYSTEM_ACTOR, SYSTEM_USER_ID,
                "OTP_RESENT", "SUCCESS", correlationId);

        // Enqueue new OTP
        String otpCipher = encryptOtp(otpCode);
        otpPublisher.enqueueOtpEvent(requestId, req.email(), otpCipher, currentKeyId(),
                newOtpExpiresAt, correlationId);

        ResendOtpResponse response = new ResendOtpResponse(
                requestId, "PENDING_OTP_VERIFICATION", maskEmail(req.email()),
                newOtpExpiresAt, remaining, nextCooldownEnd);

        selfRegRepository.insertIdempotency(requestId.toString(),
                "SELF_REGISTRATION_RESEND", normKey, payloadHash(requestId.toString()),
                serializeResendResponse(response));

        return response;
    }

    // ================================================================
    // STATUS
    // ================================================================

    public RegistrationStatusResponse getStatus(UUID requestId) {
        // Lazy reaper
        selfRegRepository.expireOverdueSelfRegistrations();

        UserProvisioningRequest req = repository.findById(requestId, false)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND,
                        "Registration request not found"));

        var otpData = selfRegRepository.findOtpData(requestId).orElse(null);
        ResendStats resendStats = loadResendStats(requestId);

        Instant otpExpiresAt = otpData != null ? otpData.expiresAt() : null;
        int resendRemaining = Math.max(0, props.resend().max() - resendStats.resentCount());

        Instant lastActivity = resendStats.resentAt() != null
                ? resendStats.resentAt() : req.createdAt();
        Instant resendAvailableAt = lastActivity.plusSeconds(props.resend().cooldownSeconds());

        boolean canResend = "PENDING_OTP_VERIFICATION".equals(req.status())
                && resendStats.resentCount() < props.resend().max()
                && Instant.now().isAfter(resendAvailableAt);

        return new RegistrationStatusResponse(
                requestId, req.status(), maskEmail(req.email()),
                otpExpiresAt, resendRemaining, resendAvailableAt, canResend);
    }

    // ================================================================
    // SCHEDULED REAPER
    // ================================================================

    @Scheduled(fixedDelayString = "${provisioner.self-registration.reaper-delay-ms:300000}")
    public void reaperScheduled() {
        if (!props.reaperEnabled()) return;
        int expired = selfRegRepository.expireOverdueSelfRegistrations();
        if (expired > 0) {
            log.info("Self-registration reaper expired {} rows", expired);
        }
    }

    // ================================================================
    // SAGA
    // ================================================================

    private void runApplySaga(UserProvisioningRequest req, String correlationId) {
        UUID partyId = req.partyId();
        if (partyId == null && req.partyDataJson() != null) {
            try {
                var partyInfo = parsePartyInfo(req.partyDataJson());
                partyId = partyClient.createParty(req.requestId(), req.branchId(),
                        partyInfo, correlationId);
                repository.setPartyId(req.requestId(), partyId);
            } catch (ProvisioningException e) {
                repository.markPartialNewTransaction(req.requestId());
                log.warn("Party creation failed: requestId={} code={}", req.requestId(), e.code());
                throw e;
            } catch (Exception e) {
                repository.markPartialNewTransaction(req.requestId());
                log.error("Unexpected Party failure: requestId={}", req.requestId(), e);
                throw failure(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.DEPENDENCY_UNAVAILABLE,
                        "Could not create Party. Please retry.");
            }
        }
        if (partyId == null) {
            repository.updateStatus(req.requestId(), "REJECTED");
            throw failure(HttpStatus.UNPROCESSABLE_ENTITY, "PARTY_REQUIRED",
                    "Registration is missing a Party reference.");
        }

        UUID keycloakUserId = selfRegRepository.findKeycloakUserId(req.requestId());
        if (keycloakUserId == null) {
            try {
                keycloakUserId = keycloakClient.createDisabledUser(new CreateKeycloakUserRequest(
                        req.username(), req.email(), req.firstName(), req.lastName(),
                        partyId, req.requestId()));
                repository.setKeycloakUserId(req.requestId(), keycloakUserId);
            } catch (UserProvisioningKeycloakClient.ProvisioningKeycloakException e) {
                repository.markPartialNewTransaction(req.requestId());
                log.warn("Keycloak user creation failed: requestId={} code={}",
                        req.requestId(), e.code());
                throw failure(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.DEPENDENCY_UNAVAILABLE,
                        "Could not create Keycloak user. Please retry.");
            } catch (Exception e) {
                repository.markPartialNewTransaction(req.requestId());
                log.error("Unexpected Keycloak failure: requestId={}", req.requestId(), e);
                throw failure(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.DEPENDENCY_UNAVAILABLE,
                        "Could not create Keycloak user. Please retry.");
            }
        }

        // Use ensureIdentityMapping to detect ownership conflicts (closes F-12)
        UUID ownerId = repository.ensureIdentityMapping(req.targetUserId(), issuerUri,
                keycloakUserId.toString(), partyId);
        if (!req.targetUserId().equals(ownerId)) {
            repository.markPartialNewTransaction(req.requestId());
            log.warn("Identity mapping conflict: requestId={} ownerId={} targetUserId={}",
                    req.requestId(), ownerId, req.targetUserId());
            throw failure(HttpStatus.CONFLICT, ErrorCodes.MAPPING_CONFLICT,
                    "Identity mapping belongs to a different user. Please contact support.");
        }

        repository.recordApplied(req.requestId(), SYSTEM_USER_ID, SYSTEM_ACTOR);
    }

    private boolean activateUser(UserProvisioningRequest req, String correlationId) {
        UUID keycloakUserId = selfRegRepository.findKeycloakUserId(req.requestId());
        try {
            var info = keycloakClient.inspectUser(keycloakUserId);
            if (!info.enabled()) {
                if (!info.passwordUpdateRequired()) {
                    throw failure(HttpStatus.CONFLICT, ErrorCodes.KEYCLOAK_STATE_INVALID,
                            "Keycloak user is missing UPDATE_PASSWORD requirement.");
                }
                keycloakClient.enableUser(info.keycloakUserId());
            }
        } catch (ProvisioningException e) {
            throw e; // already wrapped
        } catch (UserProvisioningKeycloakClient.ProvisioningKeycloakException e) {
            log.warn("Keycloak activation failed: requestId={} code={}", req.requestId(), e.code());
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.DEPENDENCY_UNAVAILABLE,
                    "Could not activate the Keycloak user. Please retry.");
        } catch (Exception e) {
            log.error("Unexpected activation failure: requestId={}", req.requestId(), e);
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.DEPENDENCY_UNAVAILABLE,
                    "Could not activate the Keycloak user. Please retry.");
        }
        repository.recordActivated(req.requestId(), SYSTEM_USER_ID, SYSTEM_ACTOR,
                "SELF_REGISTRATION_OTP_VERIFIED");
        repository.insertAudit(req.requestId(), null, req.branchId(), SYSTEM_ACTOR,
                SYSTEM_USER_ID, "SELF_REGISTRATION_COMPLETED", "SUCCESS", correlationId);

        // Password setup email — fail-open: user is already activated
        return sendPasswordSetupEmail(req, keycloakUserId, correlationId);
    }

    /**
     * Trigger the Keycloak execute-actions-email for password setup.
     * Returns {@code true} if the email was sent (or the stub swallowed it),
     * {@code false} on a non-retryable or retryable config/infra failure.
     * Never throws — user activation is already complete.
     */
    private boolean sendPasswordSetupEmail(UserProvisioningRequest req,
            UUID keycloakUserId, String correlationId) {
        if (!props.passwordSetup().enabled()) {
            return false;
        }

        // Idempotency guard — skip if already sent
        var alreadySent = selfRegRepository.findIdempotency(
                req.requestId().toString(), "SELF_REGISTRATION_PASSWORD_SETUP",
                req.requestId().toString());
        if (alreadySent.isPresent()) {
            log.info("[USER-PROVISIONING] Password setup email already sent (idempotent skip): requestId={}",
                    req.requestId());
            return true;
        }

        try {
            keycloakClient.sendPasswordSetupEmail(
                    keycloakUserId,
                    props.passwordSetup().clientId(),
                    props.passwordSetup().redirectUri(),
                    props.passwordSetup().lifespanSeconds());

            // Use REQUIRES_NEW so this idempotency record persists even if outer tx
            // rolls back, and so a failure here does NOT poison the activation tx.
            selfRegRepository.insertIdempotencyRequiresNew(
                    req.requestId().toString(), "SELF_REGISTRATION_PASSWORD_SETUP",
                    req.requestId().toString(),
                    payloadHash("password-setup:" + req.requestId()),
                    "{\"sent\":true}");

            try {
                repository.insertAudit(req.requestId(), null, req.branchId(), SYSTEM_ACTOR,
                        SYSTEM_USER_ID, "SELF_REGISTRATION_PASSWORD_SETUP_SENT", "SUCCESS",
                        correlationId);
            } catch (Exception auditEx) {
                log.warn("[USER-PROVISIONING] Could not write audit for password setup email: requestId={}",
                        req.requestId(), auditEx);
            }
            return true;

        } catch (UserProvisioningKeycloakClient.ProvisioningKeycloakException e) {
            // Both retryable (5xx) and non-retryable (400/401/403/404): do not fail activation
            if (e.conflict()) {
                log.warn("[USER-PROVISIONING] Password setup email retryable failure: "
                        + "requestId={} code={}", req.requestId(), e.code());
            } else {
                log.error("[USER-PROVISIONING] Password setup email config failure: "
                        + "requestId={} code={} — ops must fix config", req.requestId(), e.code());
            }
            try {
                repository.insertAudit(req.requestId(), null, req.branchId(), SYSTEM_ACTOR,
                        SYSTEM_USER_ID, "SELF_REGISTRATION_PASSWORD_SETUP_SENT", "FAILED",
                        correlationId);
            } catch (Exception auditEx) {
                log.warn("[USER-PROVISIONING] Could not write audit for password setup email failure: requestId={}",
                        req.requestId(), auditEx);
            }
            return false;

        } catch (Exception e) {
            log.error("[USER-PROVISIONING] Unexpected failure sending password setup email: "
                    + "requestId={}", req.requestId(), e);
            try {
                repository.insertAudit(req.requestId(), null, req.branchId(), SYSTEM_ACTOR,
                        SYSTEM_USER_ID, "SELF_REGISTRATION_PASSWORD_SETUP_SENT", "FAILED",
                        correlationId);
            } catch (Exception auditEx) {
                log.warn("[USER-PROVISIONING] Could not write audit for password setup email failure: requestId={}",
                        req.requestId(), auditEx);
            }
            return false;
        }
    }

    private static String generateOtp() {
        int min = (int) Math.pow(10, OTP_DIGITS - 1);
        int range = (int) Math.pow(10, OTP_DIGITS) - min;
        return String.valueOf(min + OTP_RANDOM.nextInt(range));
    }

    static String hashOtp(String salt, String otpCode) {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                    d.digest((salt + ":" + otpCode).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private String encryptOtp(String otpCode) {
        if (otpPublisher instanceof KafkaRegistrationOtpPublisher kafkaPublisher) {
            return kafkaPublisher.encryptOtp(otpCode);
        }
        // Stub/mock publisher — no encryption; return plaintext so callers/tests can read it
        return otpCode;
    }

    private String currentKeyId() {
        if (otpPublisher instanceof KafkaRegistrationOtpPublisher kafkaPublisher) {
            return kafkaPublisher.currentKeyId();
        }
        return "stub";
    }

    private static String maskEmail(String email) {
        if (email == null || !email.contains("@")) return email;
        int at = email.indexOf('@');
        if (at <= 1) return "***" + email.substring(at);
        return email.charAt(0) + "***" + email.substring(at);
    }

    private static String normalizeIdempotencyKey(String key) {
        if (key == null || key.isBlank()) {
            throw failure(HttpStatus.BAD_REQUEST, "MISSING_IDEMPOTENCY_KEY",
                    "Idempotency-Key header is required");
        }
        String trimmed = key.trim();
        if (trimmed.length() > 128) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key must not exceed 128 characters");
        }
        return trimmed;
    }

    private String payloadHash(Object body) {
        try {
            String json = objectMapper.writeValueAsString(body);
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256")
                            .digest(json.getBytes(StandardCharsets.UTF_8)));
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Cannot compute payload hash", e);
        }
    }

    private String buildPartyDataJson(SelfRegistrationRequest body) {
        try {
            var profile = new java.util.LinkedHashMap<String, Object>();
            profile.put("firstName", body.firstName());
            profile.put("lastName", body.lastName());
            profile.put("dateOfBirth", body.dateOfBirth());
            if (body.nationalIdHash() != null && !body.nationalIdHash().isBlank()) {
                profile.put("nationalIdHash", body.nationalIdHash());
            }
            var party = new java.util.LinkedHashMap<String, Object>();
            party.put("partyType", "INDIVIDUAL");
            party.put("displayName", body.displayName() != null && !body.displayName().isBlank()
                    ? body.displayName() : body.firstName() + " " + body.lastName());
            party.put("individualProfile", profile);
            return objectMapper.writeValueAsString(party);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize party data", e);
        }
    }

    @SuppressWarnings("unchecked")
    private CreateUserProvisioningRequest.PartyInfo parsePartyInfo(String json) {
        try {
            return objectMapper.readValue(json, CreateUserProvisioningRequest.PartyInfo.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot parse party data", e);
        }
    }

    private void requireDefaultBranchId() {
        if (props.defaultBranchId() == null || props.defaultBranchId().isBlank()) {
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "CONFIGURATION_MISSING",
                    "Self-registration is not configured for this environment");
        }
        try {
            UUID.fromString(props.defaultBranchId());
        } catch (IllegalArgumentException e) {
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "CONFIGURATION_MISSING",
                    "Self-registration branch configuration is invalid");
        }
    }

    private static UUID parseUuidOrNull(String value) {
        if (value == null || value.isBlank()) return null;
        try { return UUID.fromString(value.trim()); } catch (IllegalArgumentException e) { return null; }
    }

    private void validateRegistrationRequest(SelfRegistrationRequest body) {
        if (body == null) throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "Request body is required");
        if (!"NEW_CUSTOMER".equals(body.requestType())
                && !"LINK_EXISTING_PARTY".equals(body.requestType())) {
            throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "requestType must be NEW_CUSTOMER or LINK_EXISTING_PARTY");
        }
        if (body.username() == null || body.username().isBlank() || body.username().length() > 80
                || !body.username().matches("[a-zA-Z0-9._\\-]+")) {
            throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "username must be 1-80 characters (letters, digits, dot, hyphen, underscore)");
        }
        if (body.email() == null || body.email().isBlank() || body.email().length() > 320
                || !body.email().contains("@")) {
            throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "Valid email is required");
        }
        if (body.firstName() == null || body.firstName().isBlank() || body.firstName().length() > 120) {
            throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "firstName is required (max 120 chars)");
        }
        if (body.lastName() == null || body.lastName().isBlank() || body.lastName().length() > 120) {
            throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "lastName is required (max 120 chars)");
        }
        validateDateOfBirth(body.dateOfBirth());
        if (body.nationalIdHash() != null && !body.nationalIdHash().isBlank()
                && !body.nationalIdHash().matches("[0-9a-fA-F]{32,128}")) {
            throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "nationalIdHash must be a hex string of 32-128 characters");
        }
        if ("LINK_EXISTING_PARTY".equals(body.requestType())) {
            if (body.partyId() == null || body.partyId().isBlank()) {
                throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                        "partyId is required for LINK_EXISTING_PARTY");
            }
            try { UUID.fromString(body.partyId()); }
            catch (IllegalArgumentException e) {
                throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                        "partyId must be a valid UUID");
            }
        }
    }

    private static void validateDateOfBirth(String dob) {
        if (dob == null || dob.isBlank()) {
            throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "dateOfBirth is required (yyyy-MM-dd)");
        }
        try {
            LocalDate date = LocalDate.parse(dob);
            int age = Period.between(date, LocalDate.now()).getYears();
            if (age < 15) throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "Applicant must be at least 15 years old (Thông tư 17/2024/TT-NHNN)");
            if (age > 120) throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "dateOfBirth is not valid");
        } catch (DateTimeParseException e) {
            throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "dateOfBirth must be in yyyy-MM-dd format");
        }
    }

    private ResendStats loadResendStats(UUID requestId) {
        return selfRegRepository.findOtpData(requestId)
                .map(d -> {
                    // We need resent_count and resent_at — load directly
                    return loadResendStatsFromDb(requestId);
                }).orElse(new ResendStats(0, null));
    }

    private ResendStats loadResendStatsFromDb(UUID requestId) {
        // Load via a dedicated query on the port and map to local ResendStats
        return selfRegRepository.findResendStats(requestId)
                .map(r -> new ResendStats(r.resentCount(), r.resentAt()))
                .orElse(new ResendStats(0, null));
    }

    private SelfRegistrationResponse deserializeSelfRegResponse(String json) {
        try { return objectMapper.readValue(json, SelfRegistrationResponse.class); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
    private String serializeSelfRegResponse(SelfRegistrationResponse r) {
        try { return objectMapper.writeValueAsString(r); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
    private OtpVerificationResponse deserializeOtpResponse(String json) {
        try { return objectMapper.readValue(json, OtpVerificationResponse.class); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
    private String serializeOtpResponse(OtpVerificationResponse r) {
        try { return objectMapper.writeValueAsString(r); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
    private ResendOtpResponse deserializeResendResponse(String json) {
        try { return objectMapper.readValue(json, ResendOtpResponse.class); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
    private String serializeResendResponse(ResendOtpResponse r) {
        try { return objectMapper.writeValueAsString(r); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    static ProvisioningException failure(HttpStatus status, String code, String message) {
        return new ProvisioningException(status, code, message);
    }

    record ResendStats(int resentCount, Instant resentAt) {}
}
