package com.banking.platform.corporate.application.port.out;

import com.banking.platform.corporate.domain.ApprovalDecision;
import com.banking.platform.corporate.domain.ApprovalDecisionResponse;
import com.banking.platform.corporate.domain.ApprovalHistoryResponse;
import com.banking.platform.corporate.domain.ApprovalRequestResponse;
import java.util.List;
import java.util.UUID;

public interface ApprovalRepository {
    ApprovalRequestResponse create(UUID organizationId, String operationType,
                                   String operationReference, String makerSubject,
                                   String correlationId);

    ApprovalRequestResponse get(UUID organizationId, UUID approvalId);

    List<ApprovalRequestResponse> list(UUID organizationId);

    ApprovalDecisionResponse decide(UUID organizationId, UUID approvalId,
                                    String actorSubject, ApprovalDecision decision,
                                    String reason, String idempotencyKey,
                                    String correlationId);

    List<ApprovalHistoryResponse> history(UUID organizationId, UUID approvalId);
}
