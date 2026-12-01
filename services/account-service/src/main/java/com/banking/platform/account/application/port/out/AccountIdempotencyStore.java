package com.banking.platform.account.application.port.out;

import java.util.Optional;

public interface AccountIdempotencyStore {
    int insertReservation(String actor, String key, String payloadHash);

    Optional<Record> find(String actor, String key);

    void complete(String actor, String key, String responseBody);

    record Record(String payloadHash, String responseBody) {}
}
