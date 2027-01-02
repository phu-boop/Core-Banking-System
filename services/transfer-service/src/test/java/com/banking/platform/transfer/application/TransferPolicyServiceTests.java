package com.banking.platform.transfer.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.banking.platform.transfer.application.TransferPolicyService.TransferLimitPolicy;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TransferPolicyServiceTests {
    private static final TransferLimitPolicy INTERNAL = new TransferLimitPolicy(
            "INTERNAL", "VND", new BigDecimal("100000000.00"), new BigDecimal("500000000.00"),
            "FIXED", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, "seed", Instant.now());

    private static final TransferLimitPolicy INTERBANK = new TransferLimitPolicy(
            "INTERBANK", "VND", new BigDecimal("500000000.00"), new BigDecimal("2000000000.00"),
            "FIXED", new BigDecimal("11000.0000"), new BigDecimal("11000.00"), new BigDecimal("11000.00"),
            "seed", Instant.now());

    private static final TransferLimitPolicy CORPORATE = new TransferLimitPolicy(
            "CORPORATE_OUTBOUND", "VND", new BigDecimal("2000000000.00"), new BigDecimal("10000000000.00"),
            "PERCENT", new BigDecimal("0.0500"), new BigDecimal("10000.00"), new BigDecimal("500000.00"),
            "seed", Instant.now());

    @Test
    void calculatesFixedAndPercentFeesWithMinMaxClamping() {
        assertEquals(new BigDecimal("0.00"),
                TransferPolicyService.calculateFee(INTERNAL, new BigDecimal("500000.00")));
        assertEquals(new BigDecimal("11000.00"),
                TransferPolicyService.calculateFee(INTERBANK, new BigDecimal("500000.00")));
        // 0.05% of 10M = 5,000 -> clamped to min 10,000
        assertEquals(new BigDecimal("10000.00"),
                TransferPolicyService.calculateFee(CORPORATE, new BigDecimal("10000000.00")));
        // 0.05% of 100M = 50,000
        assertEquals(new BigDecimal("50000.00"),
                TransferPolicyService.calculateFee(CORPORATE, new BigDecimal("100000000.00")));
        // 0.05% of 2B = 1,000,000 -> clamped to max 500,000
        assertEquals(new BigDecimal("500000.00"),
                TransferPolicyService.calculateFee(CORPORATE, new BigDecimal("2000000000.00")));
    }

    @Test
    void rejectsTransfersExceedingPerTxnOrDailyLimits() {
        var perTxn = assertThrows(TransferExceptions.ValidationException.class, () ->
                TransferPolicyService.enforceLimits(
                        INTERNAL, new BigDecimal("100000000.01"), BigDecimal.ZERO));
        assertTrue(perTxn.getMessage().contains("LIMIT_PER_TXN_EXCEEDED"));

        var daily = assertThrows(TransferExceptions.ValidationException.class, () ->
                TransferPolicyService.enforceLimits(
                        INTERNAL, new BigDecimal("50000000.00"), new BigDecimal("460000000.00")));
        assertTrue(daily.getMessage().contains("LIMIT_DAILY_EXCEEDED"));

        // Exact daily limit boundary succeeds.
        TransferPolicyService.enforceLimits(
                INTERNAL, new BigDecimal("40000000.00"), new BigDecimal("460000000.00"));
    }
}
