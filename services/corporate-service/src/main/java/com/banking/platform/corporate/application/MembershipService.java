package com.banking.platform.corporate.application;

import com.banking.platform.corporate.domain.MandateResponse;
import com.banking.platform.corporate.domain.MembershipResponse;
import com.banking.platform.corporate.application.port.out.MembershipRepository;
import com.banking.platform.corporate.integration.IdentityPrincipalClient;
import com.banking.platform.corporate.web.CreateMandateRequest;
import com.banking.platform.corporate.web.CreateMembershipRequest;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

@Service
public class MembershipService {
    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,63}");
    private final MembershipRepository repository;
    private final OrganizationAuthorizationService authorization;
    private final IdentityPrincipalClient identityPrincipalClient;

    public MembershipService(MembershipRepository repository,
                             OrganizationAuthorizationService authorization,
                             IdentityPrincipalClient identityPrincipalClient) {
        this.repository = repository;
        this.authorization = authorization;
        this.identityPrincipalClient = identityPrincipalClient;
    }

    public MembershipResponse createMembership(UUID organizationId,
                                               CreateMembershipRequest request,
                                               Jwt jwt,
                                               String correlationId) {
        authorization.requireMembershipManagement(jwt, organizationId);
        if (request == null || request.userId() == null) {
            throw new MembershipValidationException("userId is required");
        }
        if (!identityPrincipalClient.findByUserId(request.userId()).isPresent()) {
            throw new MembershipValidationException("Identity principal is not active");
        }
        String roleCode = normalizeCode(request.roleCode(), "roleCode");
        return repository.createMembership(
                organizationId, request.userId(), roleCode,
                actorUserId(jwt).toString(), correlationId);
    }

    public List<MembershipResponse> listMemberships(UUID organizationId, Jwt jwt) {
        authorization.requireMembershipManagement(jwt, organizationId);
        return repository.listMemberships(organizationId);
    }

    public List<MembershipResponse> listCurrentMemberships(UUID organizationId, Jwt jwt) {
        authorization.requireApprovalRequestSubmission(jwt, organizationId);
        UUID userId = actorUserId(jwt);
        return repository.listMembershipsForUser(organizationId, userId);
    }

    public List<MandateResponse> listCurrentMandates(UUID organizationId, Jwt jwt) {
        authorization.requireApprovalRequestSubmission(jwt, organizationId);
        UUID userId = actorUserId(jwt);
        return repository.listMandatesForUser(organizationId, userId);
    }

    public MandateResponse createMandate(UUID organizationId, UUID membershipId,
                                         CreateMandateRequest request,
                                         Jwt jwt,
                                         String correlationId) {
        authorization.requireMembershipManagement(jwt, organizationId);
        if (request == null) {
            throw new MembershipValidationException("Mandate body is required");
        }
        String mandateScope = normalizeCode(request.mandateScope(), "mandateScope");
        return repository.createMandate(
                organizationId, membershipId, mandateScope,
                actorUserId(jwt).toString(), correlationId);
    }

    private String normalizeCode(String value, String field) {
        if (value == null) {
            throw new MembershipValidationException(field + " is required");
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!CODE.matcher(normalized).matches()) {
            throw new MembershipValidationException(
                    field + " must be a code of 1 to 64 uppercase letters, digits, or underscores");
        }
        return normalized;
    }

    private UUID actorUserId(Jwt jwt) {
        return identityPrincipalClient.resolve(jwt.getIssuer().toString(), jwt.getSubject())
                .filter(principal -> "ACTIVE".equals(principal.status()))
                .map(principal -> principal.userId())
                .orElseThrow(() -> new AccessDeniedException(
                        "Authenticated Identity principal is not active"));
    }

    public static class MembershipValidationException extends RuntimeException {
        public MembershipValidationException(String message) {
            super(message);
        }
    }

    public static class MembershipNotFoundException extends RuntimeException {
        public MembershipNotFoundException(UUID membershipId) {
            super("Membership not found: " + membershipId);
        }
    }
}
