package com.banking.platform.identityprovisioner.application;

import com.banking.platform.identityprovisioner.application.port.out.SelfRegistrationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Scheduled registration-expiry reaper (spec sections 10 and 12.4).
 *
 * <p>Moves overdue {@code PENDING_OTP_VERIFICATION}/{@code PARTIAL} self-registration
 * rows to {@code EXPIRED}; the BEFORE UPDATE trigger tombstones username/email so the
 * abandoned reservation is released. The same repository call also runs lazily at the
 * start of register/resend/status flows.
 */
@Component
@ConditionalOnProperty(
        name = "provisioner.self-registration.reaper-enabled",
        havingValue = "true", matchIfMissing = true)
public class SelfRegistrationReaper {

    private static final Logger log = LoggerFactory.getLogger(SelfRegistrationReaper.class);

    private final SelfRegistrationRepository selfRegistrationRepository;

    public SelfRegistrationReaper(SelfRegistrationRepository selfRegistrationRepository) {
        this.selfRegistrationRepository = selfRegistrationRepository;
    }

    @Scheduled(fixedDelayString =
            "${provisioner.self-registration.reaper-interval-ms:300000}")
    public void expireOverdueRegistrations() {
        int expired = selfRegistrationRepository.expireOverdueSelfRegistrations();
        if (expired > 0) {
            log.warn("Expired {} overdue self-registration request(s) and released their "
                    + "username/email reservations", expired);
        }
    }
}
