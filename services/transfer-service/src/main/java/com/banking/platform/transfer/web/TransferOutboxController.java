package com.banking.platform.transfer.web;

import com.banking.platform.transfer.application.port.out.TransferEventOutboxRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/internal/v1/outbox/transfer-events")
public class TransferOutboxController {
    private final TransferEventOutboxRepository repository;

    public TransferOutboxController(TransferEventOutboxRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public TransferOutboxPage list(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid pagination");
        }
        String normalized = status == null || status.isBlank() ? null : status.trim().toUpperCase();
        int offset = page * size;
        return new TransferOutboxPage(
                repository.list(normalized, offset, size),
                page,
                size,
                repository.count(normalized));
    }

    @PostMapping("/{eventId}/replay")
    public TransferOutboxReplay replay(@PathVariable UUID eventId) {
        int updated = repository.replay(eventId, Instant.now());
        if (updated != 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Outbox event is published or cannot be replayed");
        }
        return new TransferOutboxReplay(eventId, "PENDING");
    }

    public record TransferOutboxPage(
            List<TransferEventOutboxRepository.OutboxSummary> items,
            int page,
            int size,
            long total) {}

    public record TransferOutboxReplay(UUID eventId, String status) {}
}
