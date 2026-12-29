package com.banking.platform.identityprovisioner.application;

import com.banking.platform.error.contract.ErrorCodes;
import com.banking.platform.identityprovisioner.application.port.out.RegistrationOtpPublisher;
import com.banking.platform.identityprovisioner.application.port.out.SelfRegistrationRepository;
import com.banking.platform.identityprovisioner.application.port.out.SelfRegistrationRepository.OtpData;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient.CreateKeycloakUserRequest;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningPartyClient;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningRepository;
import com.banking.platform.identityprovisioner.domain.CreateUserProvisioningRequest;
import com.banking.platform.identityprovisioner.domain.OtpVerificationRequest;
import com.banking.platform.identityprovisioner.domain.OtpVerificationResponse;
import com.banking.platform.identityprovisioner.domain.SelfRegistrationRequest;
import com.banking.platform.identityprovisioner.domain.SelfRegistrationResponse;
import com.banking.platform.identityprovisioner.domain.UserProvisioningRequest;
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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SelfRegistrationService {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(SelfRegistrationService.class);

    /** System UUID used as initiator for self-registration requests (no real user). */
    static final UUID SYSTEM_USER_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000001");
    static final String SYSTEM_ACTOR = "system/self-registration";

    private static final int OTP_TTL_MINUTES = 15;
    private static final int MAX_OTP_ATTEMPTS = 5;
    private static final int RATE_LIMIT_MAX = 5;
    private static final int RATE_LIMIT_WINDOW_MINUTES = 15;

    private final UserProvisioningRepository repository;
    private final SelfRegistrationRepository selfRegRepository;
    private final UserProvisioningKeycloakClient keycloakClient;
    private final UserProvisioningPartyClient partyClient;
    private final RegistrationOtpPublisher otpPublisher;
    private final ObjectMapper objectMapper;
    private final String defaultBranchId;
    private final String issuerUri;


    private static final SecureRandom OTP_RANDOM = new SecureRandom();


    public SelfRegistrationService(
            UserProvisioningRepository repository,
            SelfRegistrationRepository selfRegRepository,
            UserProvisioningKeycloakClient keycloakClient,
            UserProvisioningPartyClient partyClient,
            RegistrationOtpPublisher otpPublisher,
            ObjectMapper objectMapper,
            @Value("${provisioner.self-registration.default-branch-id:}") String defaultBranchId,
            @Value("${provisioner.security.issuer-uri}") String issuerUri) {
        this.repository = repository;
        this.selfRegRepository = selfRegRepository;
        this.keycloakClient = keycloakClient;
        this.partyClient = partyClient;
        this.otpPublisher = otpPublisher;
        this.objectMapper = objectMapper;
        this.defaultBranchId = defaultBranchId;
        this.issuerUri = issuerUri;
    }

    // ================================================================
    // REGISTER
    // ================================================================

    @Transactional
    public SelfRegistrationResponse register(SelfRegistrationRequest body, String ipAddress,
                                              String idempotencyKey, String correlationId) {
        validateRegistrationRequest(body);
        requireDefaultBranchId();

        String normKey = normalizeIdempotencyKey(idempotencyKey);
        String payloadHash = payloadHash(body);

        // Idempotency check
        var existing = selfRegRepository.findIdempotency(ipAddress, "SELF_REGISTRATION", normKey);
        if (existing.isPresent()) {
            if (!existing.get().payloadHash().equals(payloadHash)) {
                throw failure(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                        "Idempotency-Key was already used with a different payload");
            }
            return deserializeSelfRegResponse(existing.get().responseBody());
        }

        // Rate limiting
        selfRegRepository.recordRateLimitAttempt(ipAddress, RATE_LIMIT_WINDOW_MINUTES);
        int attempts = selfRegRepository.countRateLimitAttempts(ipAddress, RATE_LIMIT_WINDOW_MINUTES);
        if (attempts > RATE_LIMIT_MAX) {
            throw failure(HttpStatus.TOO_MANY_REQUESTS, ErrorCodes.RATE_LIMITED,
                    "Too many registration attempts. Please try again later.");
        }

        // Uniqueness checks
        if (repository.findByUsername(body.username()).isPresent()) {
            throw failure(HttpStatus.CONFLICT, ErrorCodes.REGISTRATION_DUPLICATE,
                    "Username is already registered");
        }
        if (repository.findByEmail(body.email()).isPresent()) {
            throw failure(HttpStatus.CONFLICT, ErrorCodes.REGISTRATION_DUPLICATE,
                    "Email is already registered");
        }

        UUID branchId = UUID.fromString(defaultBranchId);
        UUID requestId = UUID.randomUUID();
        UUID targetUserId = UUID.randomUUID();

        // Build party data JSON for NEW_CUSTOMER
        String partyDataJson = null;
        if ("NEW_CUSTOMER".equals(body.requestType())) {
            partyDataJson = buildPartyDataJson(body);
        }

        // Generate OTP
        String otpCode = generateOtp();
        String salt = UUID.randomUUID().toString().replace("-", "");
        String otpHash = hashOtp(salt, otpCode);
        Instant otpExpiresAt = Instant.now().plusSeconds(OTP_TTL_MINUTES * 60L);

        // Insert request in PENDING_OTP_VERIFICATION status
        Instant now = Instant.now();
        UserProvisioningRequest request = new UserProvisioningRequest(
                requestId, "SELF_REGISTRATION", "PENDING_OTP_VERIFICATION",
                branchId, "LINK_EXISTING_PARTY".equals(body.requestType())
                        ? parseUuidOrNull(body.partyId()) : null,
                targetUserId, null,
                body.username(), body.email(),
                body.firstName(), body.lastName(),
                "SELF_REGISTRATION_PENDING_REVIEW", // kyc_reference placeholder
                requestId.toString(),               // customer_request_reference = requestId
                null, body.note(), partyDataJson,
                SYSTEM_USER_ID, SYSTEM_ACTOR,
                null, null, null, null, null,
                null, null, null,
                null, null, null, null,
                payloadHash, correlationId,
                now, now);
        repository.insert(request);

        // Store OTP
        selfRegRepository.storeOtp(requestId, otpHash, salt, otpExpiresAt);

        SelfRegistrationResponse response = new SelfRegistrationResponse(
                requestId, "PENDING_OTP_VERIFICATION",
                maskEmail(body.email()), otpExpiresAt);

        // Store idempotency record BEFORE publishing, so a failing DB write
        // cannot leave an OTP email sent for a rolled-back request.
        selfRegRepository.insertIdempotency(ipAddress, "SELF_REGISTRATION", normKey,
                payloadHash, serializeSelfRegResponse(response));

        // Publish OTP event to Kafka → notification-service → email.
        // PRODUCTION-GAP: publish-inside-transaction; move to transactional
        // outbox before production use.
        otpPublisher.publishOtpEvent(requestId, body.email(), otpCode, otpExpiresAt, correlationId);

        return response;
    }

    // ================================================================
    // VERIFY OTP
    // ================================================================

    /**
     * Runs without an outer transaction on purpose: OTP counters, terminal
     * REJECTED statuses, and saga step updates must persist even when a later
     * step throws. Concurrency safety comes from guarded SQL (redeem-once OTP,
     * party_id/keycloak_user_id set only when NULL, identity mapping upsert)
     * instead of a long-held row lock.
     */
    public OtpVerificationResponse verifyOtp(UUID requestId, OtpVerificationRequest body,
                                              String idempotencyKey, String correlationId) {
        if (body == null || body.otpCode() == null || body.otpCode().isBlank()
                || !body.otpCode().matches("\\d{6}")) {
            throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.OTP_INVALID,
                    "OTP must be a 6-digit number");
        }
        String normKey = normalizeIdempotencyKey(idempotencyKey);

        // Idempotency
        var existing = selfRegRepository.findIdempotency(
                requestId.toString(), "SELF_REGISTRATION_VERIFY", normKey);
        if (existing.isPresent()) {
            return deserializeOtpResponse(existing.get().responseBody());
        }

        UserProvisioningRequest req = repository.findById(requestId, false)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND,
                        "Registration request not found"));

        // PENDING_OTP_VERIFICATION is a fresh verify; PARTIAL / OTP_VERIFIED are
        // resumable states after a transient dependency failure mid-saga, where
        // the OTP was already accepted and only the remaining steps need retry.
        if (!List.of("PENDING_OTP_VERIFICATION", "PARTIAL", "OTP_VERIFIED")
                .contains(req.status())) {
            if ("COMPLETED".equals(req.status())) {
                // Already completed — idempotent replay
                OtpVerificationResponse resp = new OtpVerificationResponse(
                        requestId, "COMPLETED", req.username(), maskEmail(req.email()));
                selfRegRepository.insertIdempotency(requestId.toString(),
                        "SELF_REGISTRATION_VERIFY", normKey, payloadHash(body),
                        serializeOtpResponse(resp));
                return resp;
            }
            if ("REJECTED".equals(req.status()) || "CANCELLED".equals(req.status())) {
                throw failure(HttpStatus.CONFLICT, "REQUEST_STATUS_INVALID",
                        "Registration was rejected and cannot be verified");
            }
            throw failure(HttpStatus.CONFLICT, "REQUEST_STATUS_INVALID",
                    "Request is not in PENDING_OTP_VERIFICATION status");
        }

        // Load OTP data
        var otpData = selfRegRepository.findOtpData(requestId)
                .orElseThrow(() -> failure(HttpStatus.CONFLICT, ErrorCodes.OTP_EXPIRED,
                        "OTP not found or already redeemed"));

        if (otpData.redeemedAt() == null) {
            // Fresh verification: validate and redeem the OTP exactly once.
            // Check expiry
            if (otpData.expiresAt().isBefore(Instant.now())) {
                repository.updateStatus(requestId, "REJECTED");
                throw failure(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCodes.OTP_EXPIRED,
                        "OTP has expired. Please start a new registration.");
            }

            // Check attempt count
            int attemptCount = selfRegRepository.incrementOtpAttemptCount(requestId);
            if (attemptCount > MAX_OTP_ATTEMPTS) {
                repository.updateStatus(requestId, "REJECTED");
                throw failure(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCodes.OTP_MAX_ATTEMPTS,
                        "Too many incorrect OTP attempts. Registration has been rejected.");
            }

        // Verify OTP (constant-time comparison)
        String computedHash = hashOtp(otpData.salt(), body.otpCode());
        if (!MessageDigest.isEqual(
                computedHash.getBytes(StandardCharsets.UTF_8),
                otpData.otpCodeHash().getBytes(StandardCharsets.UTF_8))) {
            throw failure(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCodes.OTP_INVALID,
                    "Invalid OTP code. " + (MAX_OTP_ATTEMPTS - attemptCount) + " attempts remaining.");
        }

        // OTP valid — redeem exactly once; a lost race means another verify call
        // already consumed this OTP.
        if (!selfRegRepository.markOtpRedeemed(requestId)) {
            throw failure(HttpStatus.CONFLICT, ErrorCodes.OTP_EXPIRED,
                    "OTP was already redeemed. Please start a new registration.");
        }
        repository.updateStatus(requestId, "OTP_VERIFIED");
        }

        // Run apply saga inline (Party → Keycloak → mapping → role)
        runApplySaga(req, correlationId);

        // Activate immediately
        activateUser(req, correlationId);

        OtpVerificationResponse response = new OtpVerificationResponse(
                requestId, "COMPLETED", req.username(), maskEmail(req.email()));

        selfRegRepository.insertIdempotency(requestId.toString(),
                "SELF_REGISTRATION_VERIFY", normKey, payloadHash(body),
                serializeOtpResponse(response));

        return response;
    }

    // ================================================================
    // SAGA
    // ================================================================

    private void runApplySaga(UserProvisioningRequest req, String correlationId) {
        // Party step. Self-registration rows are stored with request_type
        // SELF_REGISTRATION, so the Party step must branch on the persisted state
        // (missing party_id plus party payload) rather than on request_type.
        UUID partyId = req.partyId();
        if (partyId == null && req.partyDataJson() != null) {
            try {
                var partyInfo = parsePartyInfo(req.partyDataJson());
                partyId = partyClient.createParty(req.requestId(), req.branchId(),
                        partyInfo, correlationId);
                repository.setPartyId(req.requestId(), partyId);
            } catch (ProvisioningException e) {
                // Surface the Party client's own code (e.g.
                // PARTY_CLIENT_NOT_CONFIGURED, PARTY_SERVICE_UNAVAILABLE,
                // INVALID_PARTY) instead of masking it behind a generic 503.
                repository.updateStatus(req.requestId(), "PARTIAL");
                log.warn("Party creation failed during self-registration apply: requestId={} code={} correlationId={}",
                        req.requestId(), e.code(), correlationId);
                throw e;
            } catch (Exception e) {
                repository.updateStatus(req.requestId(), "PARTIAL");
                log.error("Unexpected Party creation failure during self-registration apply: requestId={} correlationId={}",
                        req.requestId(), correlationId, e);
                throw failure(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.DEPENDENCY_UNAVAILABLE,
                        "Could not create Party. Please retry.");
            }
        }
        if (partyId == null) {
            // Fail closed instead of handing a null partyId to the Keycloak client.
            repository.updateStatus(req.requestId(), "REJECTED");
            throw failure(HttpStatus.UNPROCESSABLE_ENTITY, "PARTY_REQUIRED",
                    "Registration is missing a Party reference and cannot be applied.");
        }

        // Keycloak user step. Reuse an already-created user when resuming a
        // partially applied registration, so retries never duplicate the create.
        UUID keycloakUserId = selfRegRepository.findKeycloakUserId(req.requestId());
        if (keycloakUserId == null) {
            try {
                keycloakUserId = keycloakClient.createDisabledUser(new CreateKeycloakUserRequest(
                        req.username(), req.email(), req.firstName(), req.lastName(),
                        partyId, req.requestId()));
                repository.setKeycloakUserId(req.requestId(), keycloakUserId);
            } catch (UserProvisioningKeycloakClient.ProvisioningKeycloakException e) {
                repository.updateStatus(req.requestId(), "PARTIAL");
                log.warn("Keycloak user creation failed during self-registration apply: requestId={} code={} correlationId={}",
                        req.requestId(), e.code(), correlationId);
                throw failure(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.DEPENDENCY_UNAVAILABLE,
                        "Could not create Keycloak user (" + e.code() + "). Please retry.");
            } catch (Exception e) {
                repository.updateStatus(req.requestId(), "PARTIAL");
                log.error("Unexpected Keycloak failure during self-registration apply: requestId={} correlationId={}",
                        req.requestId(), correlationId, e);
                throw failure(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.DEPENDENCY_UNAVAILABLE,
                        "Could not create Keycloak user. Please retry.");
            }
        }

        // Identity mapping step
        selfRegRepository.insertIdentityMapping(
                req.targetUserId(), issuerUri, keycloakUserId.toString(),
                partyId, "ACTIVE");

        repository.recordApplied(req.requestId(), SYSTEM_USER_ID, SYSTEM_ACTOR);
    }

    private void activateUser(UserProvisioningRequest req, String correlationId) {
        // Re-fetch to get the keycloak_user_id set by runApplySaga
        UUID keycloakUserId = selfRegRepository.findKeycloakUserId(req.requestId());
        try {
            var info = keycloakClient.inspectUser(keycloakUserId);
            if (!info.enabled()) {
                keycloakClient.enableUser(info.keycloakUserId());
            }
        } catch (UserProvisioningKeycloakClient.ProvisioningKeycloakException e) {
            // Fail closed: keep the request in READY_TO_ACTIVATE so a later verify
            // retry (same OTP) can complete activation instead of reporting a
            // completed user that cannot log in.
            log.warn("Keycloak activation failed during self-registration: requestId={} code={} correlationId={}",
                    req.requestId(), e.code(), correlationId);
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.DEPENDENCY_UNAVAILABLE,
                    "Could not activate the Keycloak user (" + e.code() + "). Please retry.");
        } catch (Exception e) {
            // Fail closed: keep the request in READY_TO_ACTIVATE so a later verify
            // retry (same OTP) can complete activation instead of reporting a
            // completed user that cannot log in.
            log.error("Unexpected Keycloak activation failure during self-registration: requestId={} correlationId={}",
                    req.requestId(), correlationId, e);
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.DEPENDENCY_UNAVAILABLE,
                    "Could not activate the Keycloak user. Please retry.");
        }
        repository.recordActivated(req.requestId(), SYSTEM_USER_ID, SYSTEM_ACTOR,
                "SELF_REGISTRATION_OTP_VERIFIED");
    }

    // ================================================================
    // HELPERS
    // ================================================================

    private static String generateOtp() {
        int code = 100000 + OTP_RANDOM.nextInt(900000);
        return String.valueOf(code);
    }

    static String hashOtp(String salt, String otpCode) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] input = (salt + ":" + otpCode).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(digest.digest(input));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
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
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                    digest.digest(json.getBytes(StandardCharsets.UTF_8)));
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
                    ? body.displayName()
                    : body.firstName() + " " + body.lastName());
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
        if (defaultBranchId == null || defaultBranchId.isBlank()) {
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "CONFIGURATION_MISSING",
                    "Self-registration is not configured for this environment");
        }
        try {
            UUID.fromString(defaultBranchId);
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
        if (body.username() == null || body.username().isBlank()
                || body.username().length() > 80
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
        if (body.nationalIdHash() != null && !body.nationalIdHash().isBlank()) {
            if (!body.nationalIdHash().matches("[0-9a-fA-F]{32,128}")) {
                throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                        "nationalIdHash must be a hex string of 32-128 characters");
            }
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
            if (age < 15) {
                throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                        "Applicant must be at least 15 years old (Thông tư 17/2024/TT-NHNN)");
            }
            if (age > 120) {
                throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                        "dateOfBirth is not valid");
            }
        } catch (DateTimeParseException e) {
            throw failure(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                    "dateOfBirth must be in yyyy-MM-dd format");
        }
    }

    private SelfRegistrationResponse deserializeSelfRegResponse(String json) {
        try { return objectMapper.readValue(json, SelfRegistrationResponse.class); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Cannot deserialize response", e); }
    }

    private String serializeSelfRegResponse(SelfRegistrationResponse response) {
        try { return objectMapper.writeValueAsString(response); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Cannot serialize response", e); }
    }

    private OtpVerificationResponse deserializeOtpResponse(String json) {
        try { return objectMapper.readValue(json, OtpVerificationResponse.class); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Cannot deserialize response", e); }
    }

    private String serializeOtpResponse(OtpVerificationResponse response) {
        try { return objectMapper.writeValueAsString(response); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Cannot serialize response", e); }
    }

    static ProvisioningException failure(HttpStatus status, String code, String message) {
        return new ProvisioningException(status, code, message);
    }
}
