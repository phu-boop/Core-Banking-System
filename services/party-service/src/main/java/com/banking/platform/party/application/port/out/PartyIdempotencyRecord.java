package com.banking.platform.party.application.port.out;

import java.time.Instant;

public record PartyIdempotencyRecord(String payloadHash, String responseBody, Instant expiresAt) {}
