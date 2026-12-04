package com.banking.platform.corporate.application.port.out;

import com.banking.platform.corporate.application.ApprovalPolicyLevelCommand;
import com.banking.platform.corporate.domain.ApprovalPolicyResponse;
import java.util.List;
import java.util.UUID;

public interface ApprovalPolicyRepository {
    ApprovalPolicyResponse create(UUID policyId, UUID organizationId, String operationType,
                                  List<ApprovalPolicyLevelCommand> levels,
                                  String actor, String correlationId);

    List<ApprovalPolicyResponse> list(UUID organizationId, String operationType);

    ApprovalPolicyResponse activate(UUID organizationId, UUID policyId,
                                    String actor, String correlationId);
}
