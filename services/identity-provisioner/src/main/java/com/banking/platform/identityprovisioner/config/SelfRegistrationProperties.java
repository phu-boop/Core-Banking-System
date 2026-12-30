package com.banking.platform.identityprovisioner.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Typed configuration for the self-registration workflow.
 *
 * <p>All environment variable mappings are listed in services/identity-provisioner/.env.example.
 * Defaults are set for local development; production deployments must override every
 * field via environment variables or an external secret store.
 */
@ConfigurationProperties(prefix = "provisioner.self-registration")
public record SelfRegistrationProperties(
        String defaultBranchId,
        int otpTtlMinutes,
        int registrationExpiryMinutes,
        boolean reaperEnabled,
        boolean trustForwardedFor,
        Resend resend,
        RateLimit rateLimit,
        PasswordSetup passwordSetup) {

    public SelfRegistrationProperties {
        if (otpTtlMinutes <= 0) throw new IllegalStateException("otpTtlMinutes must be > 0");
        if (registrationExpiryMinutes <= 0) throw new IllegalStateException("registrationExpiryMinutes must be > 0");
        if (registrationExpiryMinutes <= otpTtlMinutes) throw new IllegalStateException(
                "registrationExpiryMinutes must be greater than otpTtlMinutes");
        if (resend == null) throw new IllegalStateException("provisioner.self-registration.resend must be set");
        if (rateLimit == null) throw new IllegalStateException("provisioner.self-registration.rate-limit must be set");
        if (passwordSetup == null) throw new IllegalStateException("provisioner.self-registration.password-setup must be set");
    }

    public record Resend(int cooldownSeconds, int max) {
        public Resend {
            if (cooldownSeconds <= 0) throw new IllegalStateException("resend.cooldownSeconds must be > 0");
            if (max < 0) throw new IllegalStateException("resend.max must be >= 0");
        }
    }

    public record RateLimit(
            int registerMaxPerIp,
            int registerMaxPerEmail,
            int resendMaxPerIp,
            int windowSeconds) {
        public RateLimit {
            if (windowSeconds <= 0) throw new IllegalStateException("rateLimit.windowSeconds must be > 0");
        }
    }

    public record PasswordSetup(
            boolean enabled,
            String clientId,
            String redirectUri,
            int lifespanSeconds) {
        public PasswordSetup {
            if (lifespanSeconds <= 0) throw new IllegalStateException(
                    "password-setup.lifespanSeconds must be > 0");
        }
    }
}
