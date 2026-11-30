package com.banking.platform.corporate.integration;

import com.banking.platform.corporate.domain.IdentityPrincipalReference;
import java.util.Optional;
import java.util.UUID;

public interface IdentityPrincipalClient {
    Optional<IdentityPrincipalReference> resolve(String issuer, String subject);

    Optional<IdentityPrincipalReference> findByUserId(UUID userId);
}
