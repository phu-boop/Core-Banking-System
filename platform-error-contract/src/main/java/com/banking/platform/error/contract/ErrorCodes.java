package com.banking.platform.error.contract;

/**
 * Versioned catalog of machine-readable error codes (RFC 9457 extension + RFC 9110 status).
 *
 * <p>Codes use the stable {@code <DOMAIN>.<REASON>} form and map 1:1 to a problem-type URI
 * under {@link BankingProblems#TYPE_BASE}. Local domain exceptions live in their own service;
 * this catalog contains only identifiers shared across service boundaries.
 */
public final class ErrorCodes {
    public static final String INVALID_CORRELATION_ID = "COMMON.INVALID_CORRELATION_ID";
    public static final String VALIDATION_FAILED = "COMMON.VALIDATION_FAILED";
    public static final String NOT_FOUND = "COMMON.NOT_FOUND";
    public static final String INTERNAL_ERROR = "COMMON.INTERNAL_ERROR";
    public static final String INVALID_TOKEN = "AUTH.INVALID_TOKEN";
    public static final String ACCESS_DENIED = "AUTH.ACCESS_DENIED";
    public static final String IDENTITY_NOT_PROVISIONED = "AUTH.IDENTITY_NOT_PROVISIONED";
    public static final String SERVICE_IDENTITY_REJECTED = "INTERNAL.SERVICE_IDENTITY_REJECTED";
    public static final String DEPENDENCY_UNAVAILABLE = "INTERNAL.DEPENDENCY_UNAVAILABLE";
    public static final String OUTCOME_UNKNOWN = "INTERNAL.OUTCOME_UNKNOWN";
    public static final String RATE_LIMITED = "REGISTRATION.RATE_LIMITED";
    public static final String OTP_INVALID = "REGISTRATION.OTP_INVALID";
    public static final String OTP_EXPIRED = "REGISTRATION.OTP_EXPIRED";
    public static final String OTP_MAX_ATTEMPTS = "REGISTRATION.OTP_MAX_ATTEMPTS";
    public static final String REGISTRATION_DUPLICATE = "REGISTRATION.DUPLICATE";
    public static final String RESEND_COOLDOWN = "REGISTRATION.RESEND_COOLDOWN";
    public static final String RESEND_LIMIT_EXCEEDED = "REGISTRATION.RESEND_LIMIT_EXCEEDED";
    public static final String REGISTRATION_STATUS_INVALID = "REGISTRATION.STATUS_INVALID";
    public static final String MAPPING_CONFLICT = "REGISTRATION.MAPPING_CONFLICT";
    public static final String KEYCLOAK_STATE_INVALID = "REGISTRATION.KEYCLOAK_STATE_INVALID";
    public static final String REGISTRATION_EXPIRED = "REGISTRATION.EXPIRED";
    public static final String REGISTRATION_MAPPING_CONFLICT = "REGISTRATION.MAPPING_CONFLICT";
    public static final String REGISTRATION_KEYCLOAK_STATE_INVALID =
            "REGISTRATION.KEYCLOAK_STATE_INVALID";

    private ErrorCodes() {}
}
