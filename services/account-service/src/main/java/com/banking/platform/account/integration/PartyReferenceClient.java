package com.banking.platform.account.integration;

import java.util.Optional;
import java.util.UUID;

public interface PartyReferenceClient {
    Optional<PartyReference> findById(UUID partyId);

    class PartyServiceUnavailableException extends RuntimeException {
        public PartyServiceUnavailableException(Throwable cause) {
            super("Party Service could not validate the reference", cause);
        }
    }
}
