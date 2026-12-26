# Notification-Service & Kafka Investigation Report
## Purpose: Adding Email OTP Channel for User Self-Registration Activation

---

## Summary

The notification-service currently consumes exactly **one Kafka topic** (`banking.transfer.events.v1`) and delivers **only IN_APP notifications** persisted to the DB. There is **no email-sending capability anywhere in the codebase** — no SMTP config, no JavaMailSender, no third-party email SDK. The delivery mechanism is a mock stub (`MockNotificationDeliveryAdapter`) that returns DELIVERED for all non-FAIL notifications.

To add an OTP email channel for user self-registration:

1. A new Kafka topic `banking.user-registration.otp.v1` is needed.
2. A new Kafka consumer (`UserRegistrationOtpEventListener`) must be added to notification-service.
3. A new DB table for OTP tokens and expiry is needed in notification-service.
4. Email delivery must be wired via `spring-boot-starter-mail` (JavaMailSender) — the **only feasible path** given the existing Spring Boot 3.5 stack. No SMTP infrastructure is configured; it must be added.
5. The identity-provisioner (or a new self-registration service) must publish events to that topic.

---

## Evidence

### Q1: Kafka Topics

**Source:** `services/notification-service/src/main/resources/application.yml`, `deploy/local/docker-compose.yml`

| Topic | Purpose | Who publishes | Who consumes |
|---|---|---|---|
| `banking.transfer.events.v1` | TransferFailed events | transfer-service | notification-service |
| `banking.transfer.events.v1.DLT` | Dead-letter for above | notification-service (via Spring error handler) | — |

No other topics are pre-created. Kafka runs in **KRaft mode** (no ZooKeeper) with `KAFKA_AUTO_CREATE_TOPICS_ENABLE: true`. The docker-compose service uses `apache/kafka:3.9.0` with `KAFKA_PROCESS_ROLES: broker,controller` and no separate topic init script — topics are created automatically on first publish/subscribe.

```yaml
# application.yml (notification-service)
notification:
  kafka:
    topic: ${TRANSFER_EVENTS_TOPIC:banking.transfer.events.v1}
    dead-letter-topic: ${NOTIFICATION_KAFKA_DLT_TOPIC:banking.transfer.events.v1.DLT}
```

### Q2 & Q3: Existing Notification Flow End-to-End

**Source:** `TransferFailedEventPublisher.java`, `TransferFailedEventListener.java`, `NotificationService.java`, `JdbcNotificationRepository.java`

**Flow:**

```
transfer-service (TransferFailedEventPublisher)
  → polls notification_outbox table (TransferEventOutboxRepository)
  → publishes JSON payload to banking.transfer.events.v1 (key = transferId, value = JSON)

notification-service (TransferFailedEventListener)
  → @KafkaListener(topics = "${notification.kafka.topic:banking.transfer.events.v1}")
  → deserializes JSON → TransferFailedEvent record
  → calls NotificationService.recordTransferFailed(event)
    → inserts into notification_schema.processed_events (idempotency check)
    → inserts into notification_schema.notifications (channel='IN_APP', status='DELIVERED')
  → NO external delivery; directly stored as delivered IN_APP notification
```

**TransferFailedEvent schema** (from `TransferFailedEvent.java`):
```java
public record TransferFailedEvent(
    UUID eventId,       // unique event ID
    String eventType,   // must be "TransferFailed"
    int schemaVersion,  // must be 1
    Instant occurredAt,
    UUID transferId,
    UUID transactionId,
    UUID recipientUserId,
    String failureCode, // validated: only "INSUFFICIENT_FUNDS" accepted
    String correlationId
)
```

### Q4: Does notification-service send emails?

**No.** The only `NotificationDeliveryPort` implementation is `MockNotificationDeliveryAdapter`:

```java
// MockNotificationDeliveryAdapter.java
@Component
public class MockNotificationDeliveryAdapter implements NotificationDeliveryPort {
    @Override
    public DeliveryResult deliver(NotificationRecord notification) {
        if ("FAIL".equalsIgnoreCase(notification.templateCode())) {
            return new DeliveryResult(NotificationStatus.FAILED, null, "MOCK_DELIVERY_FAILED");
        }
        return new DeliveryResult(NotificationStatus.DELIVERED,
                "mock-" + notification.notificationId(), null);
    }
}
```

The `NotificationDeliveryDispatcher` (which uses this port) is an `@Scheduled` outbox poller that processes records from `notification_delivery_outbox`. However, `recordTransferFailed` bypasses the outbox entirely — it directly inserts into `notifications` with `status='DELIVERED'` and `channel='IN_APP'`. The outbox dispatcher only processes records that go through `NotificationService.deliver()` → `enqueueDelivery()`.

The `NotificationDeliveryPort` interface was designed for real delivery (SMTP, push, etc.) but only the mock is wired. The outbox pattern is correctly in place for future real delivery.

### Q5: SMTP / Email Infrastructure

**None exists.** Exhaustive search for `JavaMailSender`, `smtp`, `sendgrid`, `ses`, `mailgun`, `mail` in all pom.xml files returned **zero matches**. The notification-service pom.xml contains only:

```xml
spring-boot-starter-web
spring-boot-starter-oauth2-resource-server
spring-kafka
spring-boot-starter-actuator
spring-boot-starter-jdbc
flyway-core + flyway-database-postgresql
postgresql
springdoc-openapi-starter-webmvc-ui
```

No `spring-boot-starter-mail` or any email dependency exists anywhere in the workspace.

### Q6: Notification-Service DB Schema

**Source:** `services/notification-service/src/main/resources/db/migration/`

Four migration files, in order:

**V1 — `V1__create_notification_tables.sql`**
```sql
CREATE TABLE notification_schema.notifications (
    notification_id UUID PRIMARY KEY,
    notification_key VARCHAR(255) UNIQUE NOT NULL,
    recipient_ref VARCHAR(255) NOT NULL,  -- stores user UUID as string
    template_code VARCHAR(128) NOT NULL,  -- e.g. "TRANSFER_FAILED"
    channel VARCHAR(32) NOT NULL,          -- e.g. "IN_APP", "EMAIL"
    correlation_id VARCHAR(255) NOT NULL,
    status VARCHAR(32) NOT NULL,           -- REQUESTED, DELIVERED, FAILED, UNRESOLVED
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE notification_schema.notification_attempts (
    attempt_id UUID PRIMARY KEY,
    notification_id UUID NOT NULL,
    attempt_number INTEGER NOT NULL,
    status VARCHAR(32) NOT NULL,
    provider_reference VARCHAR(255),
    error_code VARCHAR(128),
    attempted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (notification_id, attempt_number)
);
```

**V2 — `V2__create_processed_event.sql`**
```sql
CREATE TABLE notification_schema.processed_events (
    event_id VARCHAR(255) NOT NULL,
    consumer_name VARCHAR(128) NOT NULL,   -- consumer group name for idempotency
    event_type VARCHAR(128) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (event_id, consumer_name)
);
```

**V3 — `V3__create_notification_delivery_outbox.sql`**
```sql
CREATE TABLE notification_schema.notification_delivery_outbox (
    notification_id UUID PRIMARY KEY REFERENCES notification_schema.notifications(notification_id),
    status VARCHAR(32) NOT NULL CHECK (status IN ('PENDING','IN_PROGRESS','RECONCILIATION_REQUIRED','COMPLETED')),
    claim_token UUID,
    lease_expires_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
-- + dispatch_claim_token column added to notification_attempts
```

**V4 — `V4__add_in_app_transfer_notifications.sql`**
```sql
ALTER TABLE notification_schema.notifications
    ADD COLUMN resource_type VARCHAR(32),  -- e.g. "TRANSFER"
    ADD COLUMN resource_id UUID,            -- e.g. transferId
    ADD COLUMN failure_code VARCHAR(64),   -- e.g. "INSUFFICIENT_FUNDS"
    ADD COLUMN read_at TIMESTAMPTZ;        -- for IN_APP inbox read state
-- + index on (recipient_ref, created_at DESC) WHERE channel='IN_APP'
-- + GRANTs to notification_service_app
```

The `channel` column already supports values beyond `IN_APP` — it's just a VARCHAR(32). An `EMAIL` channel is architecturally valid with no schema change required to the notifications table itself.

### Q7: What Is Needed to Add `user-registration-otp` Topic

#### a. New Kafka Consumer Class

Pattern to follow: `TransferFailedEventListener.java` in `services/notification-service/src/main/java/com/banking/platform/notification/integration/`

New class: `UserRegistrationOtpEventListener.java`

```java
@Component
@ConditionalOnProperty(name = "notification.registration-otp.kafka.enabled",
        havingValue = "true", matchIfMissing = true)
public class UserRegistrationOtpEventListener {
    @KafkaListener(topics = "${notification.registration-otp.kafka.topic:banking.user-registration.otp.v1}")
    public void receive(String payload) {
        // deserialize → UserRegistrationOtpEvent
        // call NotificationService or new OtpNotificationService
    }
}
```

The event payload schema to define (analogous to `TransferFailedEvent`):
```java
public record UserRegistrationOtpEvent(
    UUID eventId,
    String eventType,     // "UserRegistrationOtp"
    int schemaVersion,    // 1
    Instant occurredAt,
    UUID requestId,       // user provisioning request ID
    String recipientEmail,
    String otpCode,       // the OTP to send (or encrypted form)
    Instant expiresAt,
    String correlationId
)
```

#### b. New DB Table for OTP Tokens

The existing `notifications` table stores the notification record, but OTP tokens require their own lifecycle (expiry, redemption). A new migration `V5__create_otp_tokens.sql` is needed:

```sql
CREATE TABLE notification_schema.otp_tokens (
    token_id UUID PRIMARY KEY,
    request_id UUID NOT NULL,          -- user provisioning request ID
    recipient_email VARCHAR(320) NOT NULL,
    otp_code_hash VARCHAR(128) NOT NULL, -- store hash, not plaintext
    expires_at TIMESTAMPTZ NOT NULL,
    redeemed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    notification_id UUID REFERENCES notification_schema.notifications(notification_id)
);

CREATE INDEX idx_otp_tokens_request ON notification_schema.otp_tokens(request_id);
CREATE INDEX idx_otp_tokens_expires ON notification_schema.otp_tokens(expires_at)
    WHERE redeemed_at IS NULL;
```

**Important:** OTP codes must never be stored in plaintext. Store a salted hash (e.g., `SHA-256(salt + code)`). The actual code value is only sent via email and never persisted in readable form.

#### c. Email-Sending Mechanism

The only feasible option given the Spring Boot 3.5 stack is **`spring-boot-starter-mail`** (which provides `JavaMailSender`). This requires:

1. Add to `pom.xml`:
   ```xml
   <dependency>
       <groupId>org.springframework.boot</groupId>
       <artifactId>spring-boot-starter-mail</artifactId>
   </dependency>
   ```

2. Add SMTP config to `application.yml`:
   ```yaml
   spring:
     mail:
       host: ${SMTP_HOST:localhost}
       port: ${SMTP_PORT:587}
       username: ${SMTP_USERNAME:}
       password: ${SMTP_PASSWORD:}
       properties:
         mail.smtp.auth: true
         mail.smtp.starttls.enable: true
   ```

3. Create a `SmtpEmailDeliveryAdapter implements NotificationDeliveryPort` that replaces the mock, or a separate `OtpEmailSender` component that the new Kafka consumer calls directly (bypassing the outbox pattern since OTPs are ephemeral).

**For local dev**, a Mailhog or Mailpit container added to `deploy/local/docker-compose.yml` provides an SMTP server without real email delivery:
```yaml
mailpit:
  image: axllent/mailpit:latest
  ports:
    - "1025:1025"   # SMTP
    - "8025:8025"   # Web UI
```

No SendGrid/SES/Mailgun SDK exists and none is feasible to add without credentials — the SMTP route works with a local mail catcher for development.

### Q8: Kafka Setup in docker-compose

**Source:** `deploy/local/docker-compose.yml`

Kafka runs in **KRaft mode** (no ZooKeeper), single-node, with:
- `KAFKA_NODE_ID: 1`, `CLUSTER_ID: MkU3OEVBNTcwNTJENDM2Qk`
- `KAFKA_PROCESS_ROLES: broker,controller`
- Listeners: INTERNAL (`kafka:29092`) for service-to-service, EXTERNAL (`localhost:9092`) for local clients
- `KAFKA_AUTO_CREATE_TOPICS_ENABLE: true` — **no topics are pre-created**; they appear on first use
- Kafka UI at port 8089 (`provectuslabs/kafka-ui:v0.7.2`)

All services connect via `KAFKA_BOOTSTRAP_SERVERS` env var. The new topic `banking.user-registration.otp.v1` will auto-create on first publish or subscribe with `auto.create.topics.enable=true`.

### Q9: NotificationKafkaConfiguration

**Source:** `services/notification-service/src/main/java/com/banking/platform/notification/config/NotificationKafkaConfiguration.java`

This class configures the **error handler** for all Kafka consumers in the service:

- `@ConditionalOnProperty(name = "notification.kafka.enabled", havingValue = "true")` — entire Kafka stack is conditional
- Uses `DeadLetterPublishingRecoverer` pointing to `${notification.kafka.dead-letter-topic}` (default: `banking.transfer.events.v1.DLT`)
- `ExponentialBackOffWithMaxRetries(retryAttempts=9)` with 1s initial, 2× multiplier, 60s max = up to ~17 minutes of retries before DLT
- `IllegalArgumentException` and `JsonProcessingException` are **not retried** — they go straight to DLT (poison pill protection)
- Metrics: `notification.kafka.retry` counter per topic/attempt, `notification.kafka.dlt_total` counter

**Issue for OTP topic:** The DLT topic is hardcoded to `banking.transfer.events.v1.DLT`. Adding a second consumer means either:
- Using a shared DLT (acceptable short-term), or
- Configuring per-consumer-factory DLT routing using `record.topic()` in the recoverer lambda (which the current code already does via the partition-based routing — but DLT topic name is shared).

The `notificationKafkaErrorHandler` bean is a single `CommonErrorHandler` applied to all listeners. For the OTP consumer, it should use a separate DLT like `banking.user-registration.otp.v1.DLT` — this means either parameterizing the existing handler or creating a second `@Bean` with a distinct qualifier.

### Q10: @ConfigurationProperties in notification-service

**Source:** `NotificationSecurityProperties.java`

One `@ConfigurationProperties` class exists, bound to `notification.security`:
```java
@ConfigurationProperties(prefix = "notification.security")
public record NotificationSecurityProperties(
    String issuerUri,      // → KEYCLOAK_ISSUER_URI
    String jwkSetUri,      // → KEYCLOAK_JWK_SET_URI
    String audience,       // → NOTIFICATION_TOKEN_AUDIENCE
    boolean allowHttp      // default false (requires HTTPS for OIDC endpoints)
)
```

The `notification.kafka.*` and `notification.outbox.*` and `notification.identity.*` sections in `application.yml` are consumed via `@Value` annotations directly (not `@ConfigurationProperties`). There is no `NotificationKafkaProperties` record — if a second Kafka section is added for OTP, creating a `@ConfigurationProperties` record would match the codebase pattern better than adding more `@Value` fields.

---

## Conclusions & Recommendations

### What exists (ready to reuse)

| Component | Reusability |
|---|---|
| Kafka KRaft setup (`deploy/local/docker-compose.yml`) | Add new topic via `auto.create.topics.enable=true` — no config change needed |
| `notification_schema.notifications` table | The `channel` column already supports `EMAIL`; reuse as-is |
| `notification_schema.processed_events` | Reuse for idempotency of OTP events with new `consumer_name` |
| `TransferFailedEventListener` pattern | Direct model for `UserRegistrationOtpEventListener` |
| `NotificationKafkaConfiguration` error handler | Reuse with a second DLT topic for the OTP consumer |
| `NotificationService.recordTransferFailed` pattern | Model for `recordRegistrationOtp` method |
| `MockNotificationDeliveryAdapter` | Keep for non-email channels; replace or supplement with real SMTP adapter for EMAIL |

### What must be built

| Item | Effort |
|---|---|
| **New event record** `UserRegistrationOtpEvent.java` | Small — model on `TransferFailedEvent` |
| **New Kafka consumer** `UserRegistrationOtpEventListener.java` | Small — model on `TransferFailedEventListener` |
| **New DB migration** `V5__create_otp_tokens.sql` | Small — new table for OTP lifecycle |
| **Add `spring-boot-starter-mail` to pom.xml** | Trivial |
| **SMTP config in `application.yml`** | Small — env vars + Mailpit for local dev |
| **`SmtpEmailDeliveryAdapter`** (or inline OTP sender) | Medium — JavaMailSender + HTML/text template + error handling |
| **OTP generation logic** (secure random, hash storage) | Medium — `SecureRandom`, hash with salt, expiry check |
| **New DLT topic** `banking.user-registration.otp.v1.DLT` | Small — add second error handler bean or extend routing in existing one |
| **Publisher side** (identity-provisioner or new service publishes to `banking.user-registration.otp.v1`) | Medium — depends on where self-registration is handled; the user-provisioning spec (Phase 2) calls this out as OTP/activation flow |
| **Mailpit in docker-compose** | Trivial — 5-line service addition |

### Key architectural decision

The existing `NotificationDeliveryPort` outbox pattern (dispatcher polling → deliver → record result) is designed for external delivery channels. For OTP emails, there are two viable approaches:

1. **Route through the outbox** — consume the Kafka event, insert a `notifications` record with `channel='EMAIL'` and `status='REQUESTED'`, let `NotificationDeliveryDispatcher` pick it up and call a real `SmtpEmailDeliveryAdapter`. Pro: uniform retry/attempt tracking. Con: adds latency; OTPs have short expiry (5–10 min), so the outbox poll delay (1s default) is acceptable, but lease expiry (120s) must be shorter than OTP TTL.

2. **Send email directly in the consumer** — the `UserRegistrationOtpEventListener` calls `JavaMailSender` directly after storing the OTP token. Pro: simpler, lower latency. Con: loses the outbox retry/attempt audit trail; a Kafka consumer failure after email was sent but before ack would re-send.

**Recommendation:** Use approach 1 (route through the outbox) for auditability, but set a short lease (30s) and check OTP expiry before sending. This matches the existing architecture, keeps delivery in one place, and gives retry/attempt history.

### Critical gap: OTP must NOT travel in the Kafka message

The `UserRegistrationOtpEvent` schema draft above includes `otpCode`. This is **wrong for a production system** — Kafka messages are readable by anyone with broker access and are retained on disk. The correct pattern is:

- The publisher generates the OTP, hashes it, stores the hash in the DB (or sends the hash in the event), and sends the plaintext only to the consumer over Kafka (acceptable for internal-only broker with no external access in this architecture — but document the trust boundary clearly).
- Alternatively, the publisher stores only the hash and a token reference; the consumer generates a fresh OTP for the email and stores its own hash. This requires a callback or the publisher must share the plaintext securely.
- For this codebase's local/dev scope, transmitting the OTP in the Kafka message is pragmatically acceptable if the broker is internal-only. Document this as a production gap.

### Summary of files to create/modify

| File | Action |
|---|---|
| `services/notification-service/pom.xml` | Add `spring-boot-starter-mail` |
| `services/notification-service/src/main/resources/application.yml` | Add `spring.mail.*` and `notification.registration-otp.kafka.*` sections |
| `services/notification-service/src/main/resources/db/migration/V5__create_otp_tokens.sql` | New table for OTP tokens |
| `services/notification-service/src/main/java/.../domain/UserRegistrationOtpEvent.java` | New event record |
| `services/notification-service/src/main/java/.../integration/UserRegistrationOtpEventListener.java` | New Kafka consumer |
| `services/notification-service/src/main/java/.../integration/SmtpEmailDeliveryAdapter.java` | Real email delivery port impl (replaces mock for EMAIL channel) |
| `services/notification-service/src/main/java/.../config/NotificationKafkaConfiguration.java` | Add second error handler bean for OTP topic DLT |
| `services/notification-service/src/main/java/.../application/NotificationService.java` | Add `recordRegistrationOtp` method |
| `services/notification-service/src/main/java/.../persistence/JdbcNotificationRepository.java` | Add OTP token insert/query methods |
| `deploy/local/docker-compose.yml` | Add Mailpit service for local SMTP |
| Publisher side (identity-provisioner or new registration service) | Publish `UserRegistrationOtpEvent` to `banking.user-registration.otp.v1` after OTP generation |
