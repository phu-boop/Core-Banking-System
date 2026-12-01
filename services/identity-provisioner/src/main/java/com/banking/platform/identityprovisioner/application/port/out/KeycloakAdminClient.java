package com.banking.platform.identityprovisioner.application.port.out;

import java.util.UUID;

public interface KeycloakAdminClient {
    KeycloakSeedUser ensureDisabledUser(UUID partyId);

    KeycloakSeedUser inspectUser(UUID keycloakUserId);

    void enableUser(UUID keycloakUserId);

    record KeycloakSeedUser(UUID keycloakUserId, String username, String email,
                            boolean enabled, boolean passwordUpdateRequired,
                            UUID partyId, String seedCode) {}
}
