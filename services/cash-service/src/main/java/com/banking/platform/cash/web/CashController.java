package com.banking.platform.cash.web;

import com.banking.platform.cash.application.CashAuthorizationService;
import com.banking.platform.cash.application.CashExceptions;
import com.banking.platform.cash.application.CashService;
import com.banking.platform.cash.application.port.out.CashRepository;
import com.banking.platform.cash.domain.CashModels.CashDrawer;
import com.banking.platform.cash.domain.CashModels.CashDecisionRequest;
import com.banking.platform.cash.domain.CashModels.CashPageResponse;
import com.banking.platform.cash.domain.CashModels.CashReceiptRecord;
import com.banking.platform.cash.domain.CashModels.CashTransactionRecord;
import com.banking.platform.cash.domain.CashModels.CreateCashRequest;
import com.banking.platform.cash.domain.CashTransactionStatus;
import com.banking.platform.cash.domain.CashTransactionType;
import com.banking.platform.cash.integration.IdentityPrincipalClient.IdentityPrincipal;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/cash")
public class CashController {
    private final CashService service;
    private final CashAuthorizationService authorization;
    private final CashRepository repository;

    public CashController(
            CashService service,
            CashAuthorizationService authorization,
            CashRepository repository) {
        this.service = service;
        this.authorization = authorization;
        this.repository = repository;
    }

    @PostMapping("/deposits")
    public CashTransactionRecord deposit(
            @RequestBody CreateCashRequest request,
            @RequestHeader(name = "Idempotency-Key") String idempotencyKey,
            @RequestHeader(name = "X-Correlation-Id", required = false) String correlationId,
            @AuthenticationPrincipal Jwt jwt) {
        IdentityPrincipal principal = authorization.requireBranchPermission(
                jwt, "cash:deposit", request.branchId());
        return service.submit(CashTransactionType.DEPOSIT, request, idempotencyKey,
                principal, jwt.getSubject(), correlationId);
    }

    @PostMapping("/withdrawals")
    public CashTransactionRecord withdraw(
            @RequestBody CreateCashRequest request,
            @RequestHeader(name = "Idempotency-Key") String idempotencyKey,
            @RequestHeader(name = "X-Correlation-Id", required = false) String correlationId,
            @AuthenticationPrincipal Jwt jwt) {
        IdentityPrincipal principal = authorization.requireBranchPermission(
                jwt, "cash:withdrawal", request.branchId());
        return service.submit(CashTransactionType.WITHDRAWAL, request, idempotencyKey,
                principal, jwt.getSubject(), correlationId);
    }

    @PostMapping("/transactions/{transactionId}/decisions")
    public CashTransactionRecord decide(
            @PathVariable UUID transactionId,
            @RequestParam UUID branchId,
            @RequestBody CashDecisionRequest request,
            @RequestHeader(name = "X-Correlation-Id", required = false) String correlationId,
            @AuthenticationPrincipal Jwt jwt) {
        IdentityPrincipal checker = authorization.requireBranchPermission(
                jwt, "cash:approve", branchId);
        return service.decide(transactionId, request, checker, jwt.getSubject(), correlationId);
    }

    @PostMapping("/transactions/{transactionId}/reconcile")
    public CashTransactionRecord reconcile(
            @PathVariable UUID transactionId,
            @RequestParam UUID branchId,
            @RequestHeader(name = "X-Correlation-Id", required = false) String correlationId,
            @AuthenticationPrincipal Jwt jwt) {
        IdentityPrincipal actor = authorization.requireBranchPermission(
                jwt, "cash:read", branchId);
        return service.reconcile(transactionId, actor, correlationId);
    }

    @GetMapping("/transactions")
    public CashPageResponse list(
            @RequestParam UUID branchId,
            @RequestParam(required = false) CashTransactionType type,
            @RequestParam(required = false) CashTransactionStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {
        authorization.requireBranchPermission(jwt, "cash:read", branchId);
        return service.list(branchId, type, status, page, size);
    }

    @GetMapping("/transactions/{transactionId}")
    public CashTransactionRecord get(
            @PathVariable UUID transactionId,
            @RequestParam UUID branchId,
            @AuthenticationPrincipal Jwt jwt) {
        authorization.requireBranchPermission(jwt, "cash:read", branchId);
        return service.get(transactionId, branchId);
    }

    @GetMapping("/transactions/{transactionId}/audit")
    public java.util.List<CashRepository.CashAuditEntry> getAudit(
            @PathVariable UUID transactionId,
            @RequestParam UUID branchId,
            @AuthenticationPrincipal Jwt jwt) {
        authorization.requireBranchPermission(jwt, "cash:read", branchId);
        return repository.findAuditByTransaction(transactionId, branchId);
    }

    @GetMapping("/receipts/{receiptId}")
    public CashReceiptRecord getReceipt(
            @PathVariable UUID receiptId,
            @RequestParam UUID branchId,
            @AuthenticationPrincipal Jwt jwt) {
        authorization.requireBranchPermission(jwt, "receipt:read", branchId);
        return service.getReceipt(receiptId, branchId);
    }

    @PostMapping("/receipts/{receiptId}/reprint")
    public CashReceiptRecord reprintReceipt(
            @PathVariable UUID receiptId,
            @RequestParam UUID branchId,
            @RequestBody(required = false) ReprintRequest request,
            @RequestHeader(name = "X-Correlation-Id", required = false) String correlationId,
            @AuthenticationPrincipal Jwt jwt) {
        IdentityPrincipal actor = authorization.requireBranchPermission(
                jwt, "receipt:reprint", branchId);
        return service.reprintReceipt(
                receiptId, branchId, actor, request != null ? request.reason() : null, correlationId);
    }

    @GetMapping("/drawer")
    public DrawerStatusResponse getDrawer(
            @RequestParam UUID branchId,
            @AuthenticationPrincipal Jwt jwt) {
        authorization.requireBranchPermission(jwt, "cash:read", branchId);
        CashDrawer drawer = repository.findDrawerByBranch(branchId).orElse(null);
        var summary = repository.summarizeBranchToday(branchId);
        return new DrawerStatusResponse(drawer, summary);
    }

    @PostMapping("/drawer/open")
    public CashDrawer openDrawer(
            @RequestParam UUID branchId,
            @RequestBody OpenDrawerRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        authorization.requireBranchPermission(jwt, "cash:approve", branchId);
        if (request == null || request.glAccountId() == null) {
            throw new CashExceptions.InvalidCashException("INVALID_GL_ACCOUNT", "glAccountId is required");
        }
        return repository.upsertDrawerOpen(UUID.randomUUID(), branchId, request.glAccountId(), "VND");
    }

    @PostMapping("/drawer/close")
    public CashDrawer closeDrawer(
            @RequestParam UUID branchId,
            @AuthenticationPrincipal Jwt jwt) {
        authorization.requireBranchPermission(jwt, "cash:approve", branchId);
        return repository.updateDrawerStatus(branchId, "CLOSED")
                .orElseThrow(() -> new CashExceptions.CashNotFoundException("Cash drawer not found"));
    }

    public record ReprintRequest(String reason) {}

    public record OpenDrawerRequest(UUID glAccountId) {}

    public record DrawerStatusResponse(CashDrawer drawer, CashRepository.DrawerDailySummary dailySummary) {}
}
