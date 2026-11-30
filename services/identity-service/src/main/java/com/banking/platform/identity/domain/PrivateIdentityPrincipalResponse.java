package com.banking.platform.identity.domain;

import java.util.UUID;

public record PrivateIdentityPrincipalResponse(
        UUID userId,
        String status) {}
