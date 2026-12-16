package com.banking.platform.notification.web;

import com.banking.platform.notification.application.NotificationService;
import com.banking.platform.notification.domain.NotificationInboxItem;
import com.banking.platform.notification.integration.IdentityPrincipalClient;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/v1/notifications")
public class NotificationInboxController {
    private final NotificationService service;
    private final IdentityPrincipalClient identity;

    public NotificationInboxController(
            NotificationService service, IdentityPrincipalClient identity) {
        this.service = service;
        this.identity = identity;
    }

    @GetMapping
    public List<NotificationInboxItem> inbox(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "50") int limit) {
        return service.inbox(currentUserId(jwt).toString(), limit);
    }

    @PostMapping("/{notificationId}/read")
    public NotificationInboxItem markRead(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID notificationId) {
        return service.markRead(notificationId, currentUserId(jwt).toString())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Notification not found"));
    }

    private UUID currentUserId(Jwt jwt) {
        if (jwt == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        IdentityPrincipalClient.IdentityPrincipal principal =
                identity.get(jwt.getTokenValue());
        if (principal == null || principal.userId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Authenticated Identity principal is not active");
        }
        return principal.userId();
    }
}
