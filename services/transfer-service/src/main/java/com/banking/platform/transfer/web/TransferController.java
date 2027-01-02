package com.banking.platform.transfer.web;

import com.banking.platform.transfer.application.ApprovalEnforcedTransferService;
import com.banking.platform.transfer.application.RetailTransferService;
import com.banking.platform.transfer.application.ChannelAuthorizationService;
import com.banking.platform.transfer.application.TransferExceptions;
import com.banking.platform.transfer.domain.RetailTransferPageResponse;
import com.banking.platform.transfer.domain.RetailTransferRequest;
import com.banking.platform.transfer.domain.RetailTransferRecord;
import com.banking.platform.transfer.domain.SubmitTransferRequest;
import com.banking.platform.transfer.domain.TransferRecord;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.time.format.DateTimeParseException;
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
@RequestMapping("/v1/transfers")
public class TransferController {
    private final ApprovalEnforcedTransferService service;
    private final RetailTransferService retailService;
    private final ChannelAuthorizationService channelAuthorization;

    public TransferController(ApprovalEnforcedTransferService service,
                              RetailTransferService retailService,
                              ChannelAuthorizationService channelAuthorization) {
        this.service = service;
        this.retailService = retailService;
        this.channelAuthorization = channelAuthorization;
    }

    @PostMapping("/internal")
    public RetailTransferRecord submitInternal(@RequestBody RetailTransferRequest request,
                                               @RequestHeader(name = "Idempotency-Key") String idempotencyKey,
                                               @AuthenticationPrincipal Jwt jwt,
                                               HttpServletRequest servletRequest) {
        channelAuthorization.requireRetailSubmit(jwt, request.processingBranchId(),
                request.sourceAccountId(), request.destinationAccountId());
        return retailService.submit(request, idempotencyKey, jwt.getSubject(),
                correlationId(servletRequest), jwt.getTokenValue());
    }

    @GetMapping("/p2p/recipients/{accountId}")
    public com.banking.platform.transfer.integration.AccountEligibilityClient.RecipientSummaryResponse lookupP2pRecipient(
            @PathVariable UUID accountId,
            @AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireActivePrincipal(jwt);
        return retailService.lookupRecipient(accountId, jwt.getTokenValue());
    }

    @PostMapping("/p2p")
    public RetailTransferRecord submitP2p(@RequestBody RetailTransferRequest request,
                                          @RequestHeader(name = "Idempotency-Key") String idempotencyKey,
                                          @AuthenticationPrincipal Jwt jwt,
                                          HttpServletRequest servletRequest) {
        channelAuthorization.requireP2pSubmit(jwt, request.processingBranchId(), request.sourceAccountId());
        return retailService.submitP2p(request, idempotencyKey, jwt.getSubject(),
                correlationId(servletRequest), jwt.getTokenValue());
    }

    @GetMapping("/internal")
    public RetailTransferPageResponse listInternal(
            @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireActivePrincipal(jwt);
        return retailService.listByActor(
                jwt.getSubject(),
                accountId,
                status,
                parseOptionalInstant(from, "from"),
                parseOptionalInstant(to, "to"),
                page,
                size,
                jwt.getTokenValue());
    }

    @GetMapping("/internal/{transferId}")
    public RetailTransferRecord getInternal(@PathVariable UUID transferId,
                                            @AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireRetailTransferRead(
                jwt, retailService.isSubmittedBy(transferId, jwt.getSubject()));
        return retailService.get(transferId);
    }

    @PostMapping("/internal/{transferId}/reconcile")
    public RetailTransferRecord reconcileInternal(@PathVariable UUID transferId,
                                                  @AuthenticationPrincipal Jwt jwt,
                                                  HttpServletRequest servletRequest) {
        channelAuthorization.requireRetailTransferRead(
                jwt, retailService.isSubmittedBy(transferId, jwt.getSubject()));
        return retailService.reconcile(
                transferId, jwt.getSubject(), correlationId(servletRequest));
    }

    @PostMapping
    public TransferRecord submit(@RequestBody SubmitTransferRequest request,
                                 @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
                                 @AuthenticationPrincipal Jwt jwt,
                                 HttpServletRequest servletRequest) {
        if (request.organizationId() == null) {
            throw new IllegalArgumentException("organizationId is required");
        }
        channelAuthorization.requireCorporateSubmit(jwt, request.organizationId());
        return service.submit(request, idempotencyKey, jwt.getSubject(),
                jwt.getTokenValue(), correlationId(servletRequest));
    }

    @GetMapping
    public ApprovalEnforcedTransferService.TransferPageResponse list(
            @RequestParam UUID organizationId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireOrganizationList(jwt, organizationId);
        return service.listByOrganization(organizationId, status, page, size);
    }

    @GetMapping("/{transferId}")
    public TransferRecord get(
            @PathVariable UUID transferId, @AuthenticationPrincipal Jwt jwt) {
        TransferRecord transfer = service.get(transferId);
        requireTransferRead(jwt, transfer);
        return transfer;
    }

    @PostMapping("/{transferId}/approval/refresh")
    public TransferRecord refresh(@PathVariable UUID transferId,
                                  @RequestBody(required = false) SubmitTransferRequest ignored,
                                  @AuthenticationPrincipal Jwt jwt,
                                  HttpServletRequest servletRequest) {
        TransferRecord transfer = service.get(transferId);
        channelAuthorization.requireApprovalRefresh(jwt, transfer.organizationId());
        return service.refreshApproval(transfer.organizationId(), transferId,
                jwt.getTokenValue(), jwt.getSubject(), correlationId(servletRequest));
    }

    @PostMapping("/{transferId}/payment/refresh")
    public TransferRecord refreshPayment(@PathVariable UUID transferId,
                                         @AuthenticationPrincipal Jwt jwt,
                                         HttpServletRequest servletRequest) {
        TransferRecord transfer = service.get(transferId);
        channelAuthorization.requirePaymentRefresh(jwt, transfer.organizationId());
        return service.refreshPayment(transferId, jwt.getTokenValue(),
                jwt.getSubject(), correlationId(servletRequest));
    }

    @PostMapping("/{transferId}/execute")
    public TransferRecord execute(@PathVariable UUID transferId,
                                  @AuthenticationPrincipal Jwt jwt,
                                  HttpServletRequest servletRequest) {
        TransferRecord transfer = service.get(transferId);
        channelAuthorization.requireTransferExecution(jwt, transfer.organizationId());
        return service.requestExecution(transferId, jwt.getSubject(), correlationId(servletRequest));
    }

    @PostMapping("/{transferId}/cancel")
    public TransferRecord cancel(@PathVariable UUID transferId,
                                 @AuthenticationPrincipal Jwt jwt) {
        TransferRecord transfer = service.get(transferId);
        requireTransferRead(jwt, transfer);
        service.cancel(transferId);
        return service.get(transferId);
    }

    private String correlationId(HttpServletRequest request) {
        Object value = request.getAttribute(CorrelationIdFilter.ATTRIBUTE);
        return value instanceof String text ? text : "";
    }

    private void requireTransferRead(Jwt jwt, TransferRecord transfer) {
        channelAuthorization.requireTransferRead(
                jwt, transfer.organizationId(), jwt.getSubject().equals(transfer.makerSubject()));
    }

    private Instant parseOptionalInstant(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(raw.trim());
        } catch (DateTimeParseException exception) {
            throw new TransferExceptions.ValidationException(
                    field + " must be a valid ISO-8601 instant");
        }
    }

}
