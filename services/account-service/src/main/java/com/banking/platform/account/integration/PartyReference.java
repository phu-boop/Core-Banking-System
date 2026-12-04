package com.banking.platform.account.integration;

import java.util.UUID;

public record PartyReference(UUID partyId, String partyType, String status) {}
