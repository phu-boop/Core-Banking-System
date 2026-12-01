package com.banking.platform.identity.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class IdentityPrincipalReferenceTests {
    @Test
    void preservesOpaqueReferenceForIssuerAndSubject() {
        assertThat(IdentityPrincipalReference.opaque(
                "https://idp.example/realms/banking", "external-subject"))
                .isEqualTo("sha256:d1fe02b70475b83f53a9c2b552f1b716556bae4b6aca141345afba7afecf2496");
    }
}
