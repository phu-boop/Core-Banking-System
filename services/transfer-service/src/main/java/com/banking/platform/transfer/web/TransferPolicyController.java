package com.banking.platform.transfer.web;

import com.banking.platform.transfer.application.ChannelAuthorizationService;
import com.banking.platform.transfer.application.TransferPolicyService;
import com.banking.platform.transfer.application.TransferPolicyService.TransferFeeQuote;
import com.banking.platform.transfer.application.TransferPolicyService.TransferLimitPolicy;
import com.banking.platform.transfer.application.TransferPolicyService.UpdatePolicyRequest;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/transfer-policies")
public class TransferPolicyController {
    private final TransferPolicyService policies;
    private final ChannelAuthorizationService channelAuthorization;

    public TransferPolicyController(
            TransferPolicyService policies,
            ChannelAuthorizationService channelAuthorization) {
        this.policies = policies;
        this.channelAuthorization = channelAuthorization;
    }

    @GetMapping
    public List<TransferLimitPolicy> list(@AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireActivePrincipal(jwt);
        return policies.listAll();
    }

    @GetMapping("/quote")
    public TransferFeeQuote quote(
            @RequestParam String operationType,
            @RequestParam BigDecimal amount,
            @AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireActivePrincipal(jwt);
        return policies.quote(operationType, amount);
    }

    @GetMapping("/audit")
    public List<TransferPolicyService.TransferPolicyAuditEntry> audit(
            @RequestParam(required = false) String operationType,
            @RequestParam(defaultValue = "25") int limit,
            @AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requirePolicyAdmin(jwt);
        return policies.listAudit(operationType, limit);
    }

    @PutMapping("/{operationType}")
    public TransferLimitPolicy update(
            @PathVariable String operationType,
            @RequestBody UpdatePolicyRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requirePolicyAdmin(jwt);
        return policies.update(operationType, request, jwt.getSubject());
    }
}
