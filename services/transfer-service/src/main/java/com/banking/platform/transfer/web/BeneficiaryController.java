package com.banking.platform.transfer.web;

import com.banking.platform.transfer.application.ChannelAuthorizationService;
import com.banking.platform.transfer.application.TransferExceptions;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/beneficiaries")
public class BeneficiaryController {
    private final JdbcTemplate jdbc;
    private final ChannelAuthorizationService channelAuthorization;

    public BeneficiaryController(
            JdbcTemplate jdbc,
            ChannelAuthorizationService channelAuthorization) {
        this.jdbc = jdbc;
        this.channelAuthorization = channelAuthorization;
    }

    @GetMapping
    public List<BeneficiaryResponse> list(@AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireActivePrincipal(jwt);
        return jdbc.query("""
                SELECT beneficiary_id, nickname, beneficiary_type,
                       destination_reference, bank_code, created_at, updated_at
                FROM transfer_schema.beneficiary
                WHERE owner_subject = ?
                ORDER BY created_at DESC, beneficiary_id DESC
                """, (rs, rowNum) -> new BeneficiaryResponse(
                rs.getObject("beneficiary_id", UUID.class),
                rs.getString("nickname"),
                rs.getString("beneficiary_type"),
                rs.getString("destination_reference"),
                rs.getString("bank_code"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant()), jwt.getSubject());
    }

    @PostMapping
    public ResponseEntity<BeneficiaryResponse> create(
            @RequestBody CreateBeneficiaryRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireActivePrincipal(jwt);
        if (request == null) {
            throw new TransferExceptions.ValidationException("Request body is required");
        }
        String nickname = request.nickname() == null ? "" : request.nickname().trim();
        String type = request.beneficiaryType() == null ? "" : request.beneficiaryType().trim().toUpperCase();
        String destination = request.destinationReference() == null ? "" : request.destinationReference().trim();
        String bankCode = request.bankCode() == null || request.bankCode().isBlank()
                ? null : request.bankCode().trim().toUpperCase();

        if (nickname.isEmpty() || nickname.length() > 120) {
            throw new TransferExceptions.ValidationException("nickname must be 1..120 characters");
        }
        if (!"INTERNAL".equals(type) && !"INTERBANK".equals(type)) {
            throw new TransferExceptions.ValidationException("beneficiaryType must be INTERNAL or INTERBANK");
        }
        if (destination.isEmpty() || destination.length() > 255) {
            throw new TransferExceptions.ValidationException("destinationReference is required");
        }
        if ("INTERNAL".equals(type)) {
            try {
                UUID.fromString(destination);
            } catch (IllegalArgumentException exception) {
                throw new TransferExceptions.ValidationException(
                        "INTERNAL beneficiary destinationReference must be an account UUID");
            }
            bankCode = null;
        } else if (bankCode == null || bankCode.length() > 32) {
            throw new TransferExceptions.ValidationException(
                    "bankCode (1..32 chars) is required for INTERBANK beneficiaries");
        }

        UUID beneficiaryId = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO transfer_schema.beneficiary
                    (beneficiary_id, owner_subject, nickname, beneficiary_type,
                     destination_reference, bank_code, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, beneficiaryId, jwt.getSubject(), nickname, type, destination, bankCode,
                Timestamp.from(now), Timestamp.from(now));
        return ResponseEntity.status(HttpStatus.CREATED).body(new BeneficiaryResponse(
                beneficiaryId, nickname, type, destination, bankCode, now, now));
    }

    @PatchMapping("/{beneficiaryId}")
    public BeneficiaryResponse update(
            @PathVariable UUID beneficiaryId,
            @RequestBody CreateBeneficiaryRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireActivePrincipal(jwt);
        if (request == null) {
            throw new TransferExceptions.ValidationException("Request body is required");
        }
        String nickname = request.nickname() == null ? "" : request.nickname().trim();
        String type = request.beneficiaryType() == null ? "" : request.beneficiaryType().trim().toUpperCase();
        String destination = request.destinationReference() == null ? "" : request.destinationReference().trim();
        String bankCode = request.bankCode() == null || request.bankCode().isBlank()
                ? null : request.bankCode().trim().toUpperCase();

        if (nickname.isEmpty() || nickname.length() > 120) {
            throw new TransferExceptions.ValidationException("nickname must be 1..120 characters");
        }
        if (!"INTERNAL".equals(type) && !"INTERBANK".equals(type)) {
            throw new TransferExceptions.ValidationException("beneficiaryType must be INTERNAL or INTERBANK");
        }
        if (destination.isEmpty() || destination.length() > 255) {
            throw new TransferExceptions.ValidationException("destinationReference is required");
        }
        if ("INTERNAL".equals(type)) {
            try {
                UUID.fromString(destination);
            } catch (IllegalArgumentException exception) {
                throw new TransferExceptions.ValidationException(
                        "INTERNAL beneficiary destinationReference must be an account UUID");
            }
            bankCode = null;
        } else if (bankCode == null || bankCode.length() > 32) {
            throw new TransferExceptions.ValidationException(
                    "bankCode (1..32 chars) is required for INTERBANK beneficiaries");
        }

        Instant now = Instant.now();
        int updated = jdbc.update("""
                UPDATE transfer_schema.beneficiary
                SET nickname = ?, beneficiary_type = ?, destination_reference = ?,
                    bank_code = ?, updated_at = ?
                WHERE beneficiary_id = ? AND owner_subject = ?
                """, nickname, type, destination, bankCode, Timestamp.from(now), beneficiaryId, jwt.getSubject());
        if (updated == 0) {
            throw new TransferExceptions.NotFoundException(beneficiaryId);
        }
        return jdbc.query("""
                SELECT beneficiary_id, nickname, beneficiary_type,
                       destination_reference, bank_code, created_at, updated_at
                FROM transfer_schema.beneficiary
                WHERE beneficiary_id = ? AND owner_subject = ?
                """, (rs, rowNum) -> new BeneficiaryResponse(
                rs.getObject("beneficiary_id", UUID.class),
                rs.getString("nickname"),
                rs.getString("beneficiary_type"),
                rs.getString("destination_reference"),
                rs.getString("bank_code"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant()), beneficiaryId, jwt.getSubject())
                .stream()
                .findFirst()
                .orElseThrow(() -> new TransferExceptions.NotFoundException(beneficiaryId));
    }

    @DeleteMapping("/{beneficiaryId}")
    public ResponseEntity<Void> delete(
            @PathVariable UUID beneficiaryId,
            @AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireActivePrincipal(jwt);
        int deleted = jdbc.update("""
                DELETE FROM transfer_schema.beneficiary
                WHERE beneficiary_id = ? AND owner_subject = ?
                """, beneficiaryId, jwt.getSubject());
        if (deleted == 0) {
            throw new TransferExceptions.NotFoundException(beneficiaryId);
        }
        return ResponseEntity.noContent().build();
    }

    public record CreateBeneficiaryRequest(
            String nickname,
            String beneficiaryType,
            String destinationReference,
            String bankCode) {
    }

    public record BeneficiaryResponse(
            UUID beneficiaryId,
            String nickname,
            String beneficiaryType,
            String destinationReference,
            String bankCode,
            Instant createdAt,
            Instant updatedAt) {
    }
}
