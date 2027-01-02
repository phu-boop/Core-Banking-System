package com.banking.platform.notification.web;

import com.banking.platform.notification.application.NotificationService;
import com.banking.platform.notification.domain.NotificationAttempt;
import com.banking.platform.notification.domain.NotificationRecord;
import com.banking.platform.notification.domain.NotificationRequest;
import com.banking.platform.notification.domain.NotificationListResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

@RestController
@RequestMapping("/internal/notifications")
public class NotificationController {
    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @PostMapping
    public NotificationRecord request(@RequestBody NotificationRequest request) {
        return service.request(request);
    }

    @GetMapping("/outbox")
    public NotificationService.NotificationOutboxPage outbox(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return service.listOutbox(status, page, size);
    }

    @PostMapping("/outbox/{notificationId}/replay")
    public org.springframework.http.ResponseEntity<Void> replayOutbox(
            @PathVariable UUID notificationId) {
        if (!service.replayOutbox(notificationId)) {
            return org.springframework.http.ResponseEntity
                    .status(org.springframework.http.HttpStatus.CONFLICT)
                    .build();
        }
        return org.springframework.http.ResponseEntity.noContent().build();
    }

    @GetMapping
    public NotificationListResponse list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) String templateCode,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return service.list(status, channel, templateCode, page, size);
    }

    @PostMapping("/{notificationId}/deliver")
    public NotificationRecord deliver(@PathVariable UUID notificationId) {
        return service.deliver(notificationId);
    }

    @GetMapping("/{notificationId}")
    public NotificationRecord get(@PathVariable UUID notificationId) {
        return service.get(notificationId);
    }

    @GetMapping("/{notificationId}/attempts")
    public List<NotificationAttempt> attempts(@PathVariable UUID notificationId) {
        return service.attempts(notificationId);
    }
}
