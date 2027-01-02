package com.banking.platform.transfer.application;

import com.banking.platform.transfer.application.port.out.TransferPolicyRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferPolicyService {
    private static final ZoneId BANK_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Set<String> SUPPORTED_TYPES = Set.of(
            "INTERNAL", "INTERBANK", "CORPORATE_OUTBOUND");
    private static final Set<String> SUPPORTED_FEE_MODES = Set.of("FIXED", "PERCENT");
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    private final TransferPolicyRepository repository;

    public TransferPolicyService(TransferPolicyRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<TransferLimitPolicy> listAll() {
        return repository.findAll();
    }

    @Transactional(readOnly = true)
    public TransferLimitPolicy findRequired(String operationType) {
        String normalized = normalizeType(operationType);
        return repository.findByOperationType(normalized)
                .orElseThrow(() -> new TransferExceptions.ValidationException(
                        "No limit policy configured for operationType: " + normalized));
    }

    @Transactional(readOnly = true)
    public TransferFeeQuote quote(String operationType, BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new TransferExceptions.ValidationException("amount must be greater than 0");
        }
        BigDecimal normalizedAmount = amount.setScale(2, RoundingMode.HALF_UP);
        TransferLimitPolicy policy = findRequired(operationType);
        BigDecimal fee = calculateFee(policy, normalizedAmount);
        return new TransferFeeQuote(
                policy.operationType(),
                policy.currency(),
                normalizedAmount,
                fee,
                normalizedAmount.add(fee),
                policy.maxPerTxnAmount(),
                policy.maxDailyAmount(),
                policy.feeMode(),
                policy.feeValue(),
                normalizedAmount.compareTo(policy.maxPerTxnAmount()) <= 0);
    }

    @Transactional
    public TransferLimitPolicy update(String operationType, UpdatePolicyRequest request, String updatedBy) {
        String normalized = normalizeType(operationType);
        if (request == null) {
            throw new TransferExceptions.ValidationException("Request body is required");
        }
        BigDecimal maxPerTxn = requirePositive(request.maxPerTxnAmount(), "maxPerTxnAmount");
        BigDecimal maxDaily = requirePositive(request.maxDailyAmount(), "maxDailyAmount");
        if (maxDaily.compareTo(maxPerTxn) < 0) {
            throw new TransferExceptions.ValidationException(
                    "maxDailyAmount must be greater than or equal to maxPerTxnAmount");
        }
        String feeMode = request.feeMode() == null ? "" : request.feeMode().trim().toUpperCase();
        if (!SUPPORTED_FEE_MODES.contains(feeMode)) {
            throw new TransferExceptions.ValidationException("feeMode must be FIXED or PERCENT");
        }
        BigDecimal feeValue = requireNonNegative(request.feeValue(), "feeValue");
        if ("PERCENT".equals(feeMode) && feeValue.compareTo(ONE_HUNDRED) > 0) {
            throw new TransferExceptions.ValidationException("PERCENT feeValue must not exceed 100");
        }
        BigDecimal minFee = request.minFeeAmount() == null
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : requireNonNegative(request.minFeeAmount(), "minFeeAmount");
        BigDecimal maxFee = request.maxFeeAmount() == null
                ? null
                : requireNonNegative(request.maxFeeAmount(), "maxFeeAmount");
        if (maxFee != null && maxFee.compareTo(minFee) < 0) {
            throw new TransferExceptions.ValidationException(
                    "maxFeeAmount must be greater than or equal to minFeeAmount");
        }

        TransferLimitPolicy before = findRequired(normalized);
        int updated = repository.updatePolicy(
                normalized,
                maxPerTxn.setScale(2, RoundingMode.HALF_UP),
                maxDaily.setScale(2, RoundingMode.HALF_UP),
                feeMode,
                feeValue.setScale(4, RoundingMode.HALF_UP),
                minFee.setScale(2, RoundingMode.HALF_UP),
                maxFee == null ? null : maxFee.setScale(2, RoundingMode.HALF_UP),
                updatedBy,
                Instant.now());
        if (updated == 0) {
            throw new TransferExceptions.ValidationException(
                    "Unknown operationType: " + normalized);
        }
        TransferLimitPolicy after = findRequired(normalized);
        repository.recordAudit(before, after, updatedBy);
        return after;
    }

    @Transactional(readOnly = true)
    public List<TransferPolicyAuditEntry> listAudit(String operationType, int limit) {
        return repository.listAudit(operationType, limit);
    }

    @Transactional(readOnly = true)
    public void enforceRetailLimit(UUID sourceAccountId, BigDecimal amount) {
        TransferLimitPolicy policy = findRequired("INTERNAL");
        Instant startOfDay = LocalDate.now(BANK_ZONE).atStartOfDay(BANK_ZONE).toInstant();
        BigDecimal usedToday = repository.sumRetailUsageSince(sourceAccountId, startOfDay);
        enforceLimits(policy, amount, usedToday);
    }

    @Transactional(readOnly = true)
    public void enforceCorporateLimit(UUID organizationId, String operationType, BigDecimal amount, String currency) {
        if (!"VND".equalsIgnoreCase(currency)) {
            return;
        }
        String normalized = operationType == null ? "" : operationType.trim().toUpperCase();
        if (!SUPPORTED_TYPES.contains(normalized)) {
            return;
        }
        TransferLimitPolicy policy = findRequired(normalized);
        Instant startOfDay = LocalDate.now(BANK_ZONE).atStartOfDay(BANK_ZONE).toInstant();
        BigDecimal usedToday = repository.sumCorporateUsageSince(organizationId, normalized, startOfDay);
        enforceLimits(policy, amount, usedToday);
    }

    public static BigDecimal calculateFee(TransferLimitPolicy policy, BigDecimal amount) {
        BigDecimal rawFee = "PERCENT".equals(policy.feeMode())
                ? amount.multiply(policy.feeValue()).divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP)
                : policy.feeValue().setScale(2, RoundingMode.HALF_UP);
        if (policy.minFeeAmount() != null && rawFee.compareTo(policy.minFeeAmount()) < 0) {
            rawFee = policy.minFeeAmount().setScale(2, RoundingMode.HALF_UP);
        }
        if (policy.maxFeeAmount() != null && rawFee.compareTo(policy.maxFeeAmount()) > 0) {
            rawFee = policy.maxFeeAmount().setScale(2, RoundingMode.HALF_UP);
        }
        return rawFee;
    }

    public static void enforceLimits(TransferLimitPolicy policy, BigDecimal amount, BigDecimal usedToday) {
        if (amount.compareTo(policy.maxPerTxnAmount()) > 0) {
            throw new TransferExceptions.ValidationException(
                    "LIMIT_PER_TXN_EXCEEDED: Amount exceeds per-transaction limit of "
                            + policy.maxPerTxnAmount().toPlainString() + " " + policy.currency());
        }
        BigDecimal safeUsed = usedToday == null ? BigDecimal.ZERO : usedToday;
        if (safeUsed.add(amount).compareTo(policy.maxDailyAmount()) > 0) {
            throw new TransferExceptions.ValidationException(
                    "LIMIT_DAILY_EXCEEDED: Transfer exceeds daily limit of "
                            + policy.maxDailyAmount().toPlainString() + " " + policy.currency());
        }
    }

    private static String normalizeType(String operationType) {
        String normalized = operationType == null ? "" : operationType.trim().toUpperCase();
        if (!SUPPORTED_TYPES.contains(normalized)) {
            throw new TransferExceptions.ValidationException(
                    "operationType must be one of INTERNAL, INTERBANK, CORPORATE_OUTBOUND");
        }
        return normalized;
    }

    private static BigDecimal requirePositive(BigDecimal value, String field) {
        if (value == null || value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new TransferExceptions.ValidationException(field + " must be greater than 0");
        }
        return value;
    }

    private static BigDecimal requireNonNegative(BigDecimal value, String field) {
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            throw new TransferExceptions.ValidationException(field + " must be >= 0");
        }
        return value;
    }

    public record TransferLimitPolicy(
            String operationType,
            String currency,
            BigDecimal maxPerTxnAmount,
            BigDecimal maxDailyAmount,
            String feeMode,
            BigDecimal feeValue,
            BigDecimal minFeeAmount,
            BigDecimal maxFeeAmount,
            String updatedBy,
            Instant updatedAt) {
    }

    public record TransferFeeQuote(
            String operationType,
            String currency,
            BigDecimal amount,
            BigDecimal feeAmount,
            BigDecimal totalDebitAmount,
            BigDecimal maxPerTxnAmount,
            BigDecimal maxDailyAmount,
            String feeMode,
            BigDecimal feeValue,
            boolean withinPerTxnLimit) {
    }

    public record UpdatePolicyRequest(
            BigDecimal maxPerTxnAmount,
            BigDecimal maxDailyAmount,
            String feeMode,
            BigDecimal feeValue,
            BigDecimal minFeeAmount,
            BigDecimal maxFeeAmount) {
    }

    public record TransferPolicyAuditEntry(
            UUID auditId,
            String operationType,
            BigDecimal beforeMaxPerTxnAmount,
            BigDecimal beforeMaxDailyAmount,
            String beforeFeeMode,
            BigDecimal beforeFeeValue,
            BigDecimal afterMaxPerTxnAmount,
            BigDecimal afterMaxDailyAmount,
            String afterFeeMode,
            BigDecimal afterFeeValue,
            String actorSubject,
            Instant createdAt) {
    }
}
