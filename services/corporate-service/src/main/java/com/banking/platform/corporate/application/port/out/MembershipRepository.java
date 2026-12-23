package com.banking.platform.corporate.application.port.out;

import com.banking.platform.corporate.domain.MandateResponse;
import com.banking.platform.corporate.domain.MembershipResponse;
import java.util.List;
import java.util.UUID;

public interface MembershipRepository {
    MembershipResponse createMembership(UUID organizationId, UUID userId,
                                        String roleCode, String actor,
                                        String correlationId);

    List<MembershipResponse> listMemberships(UUID organizationId);

    List<MembershipResponse> listMembershipsForUser(UUID organizationId, UUID userId);

    List<MandateResponse> listMandatesForUser(UUID organizationId, UUID userId);

    MandateResponse createMandate(UUID organizationId, UUID membershipId,
                                  String mandateScope, String actor,
                                  String correlationId);
}
