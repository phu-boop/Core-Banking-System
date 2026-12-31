package com.banking.platform.party.application;

import com.banking.platform.party.integration.IdentityPrincipal;
import com.banking.platform.party.integration.IdentityPrincipalClient;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

@Component
public class PartyAuthorizationService {
    private final IdentityPrincipalClient identityPrincipalClient;

    public PartyAuthorizationService(IdentityPrincipalClient identityPrincipalClient) {
        this.identityPrincipalClient = identityPrincipalClient;
    }

    public void requireResourceScope(String accessToken, String permission, UUID partyId) {
        IdentityPrincipal principal = identityPrincipalClient.currentPrincipal(accessToken);
        boolean mappedPartyMatches = partyId.equals(principal.partyId());
        boolean hasSelfGrant = principal.grants().stream().anyMatch(grant ->
                permission.equals(grant.permission())
                        && "SELF".equals(grant.scopeType())
                        && partyId.toString().equals(grant.scopeId()));
        if (!mappedPartyMatches || !hasSelfGrant) {
            throw new AccessDeniedException("Matching Identity Party grant is required");
        }
    }

    public void requireBranchLookup(String accessToken, UUID branchId) {
        IdentityPrincipal principal = identityPrincipalClient.currentPrincipal(accessToken);
        boolean hasBranchGrant = principal.grants().stream().anyMatch(grant ->
                "party:lookup".equals(grant.permission())
                        && "BRANCH".equals(grant.scopeType())
                        && branchId.toString().equals(grant.scopeId()));
        if (!hasBranchGrant) {
            throw new AccessDeniedException("Branch party:lookup grant is required");
        }
    }
}
