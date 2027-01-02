# Outbox Backlog, Retry, and Replay Runbook

**Status:** Local/dev TransferFailed publishing and Notification consumption are implemented. Production broker topology, monitoring, retention, and replay workflow are still open. Payment and Notification also have separate database-backed provider-dispatch queues; they are not broker event outboxes and do not implement this runbook's replay or dead-letter procedures.

## Scope and guardrails

- The producer owns its outbox and domain data in the same service-owned database transaction. Consumers own their processed-event/idempotency records.
- Kafka is approved only for the local/dev `TransferFailed` → Notification flow. Do not extend it to other event types without a separate decision.
- Transfer outbox polling retries publish failures with exponential backoff capped at 60 seconds until Kafka acknowledges the event. Notification retries consumer failures for at most 10 total attempts, starting at 1 second and capped at 60 seconds, then routes them to `banking.transfer.events.v1.DLT`.
- The Transfer outbox claims events with a two-minute lease and processes up to 50 records per poll. Delivery is at-least-once; Notification deduplicates by event ID and a unique transfer notification key.
- The local Keycloak realm config adds the `notification-service` audience to `core-banking-web` tokens. Keycloak realm import does not overwrite an existing realm; for an already-initialized local realm, add the same access-token audience mapper to the web client before testing the inbox.
- Never update/delete outbox rows or broker messages directly, bypass consumer idempotency, or replay financial events to reduce a backlog.
- For the implemented retail path, only a definite Ledger `INSUFFICIENT_FUNDS` rejection produces `TransferFailed`. Timeouts and 5xx responses remain `PROCESSING`; they are not evidence that an operation failed. Other event types remain governed by their own contracts.
- Payment and Notification dispatch workers do not automatically retry an ambiguous provider result or expired worker lease. Payment exposes provider reconciliation; Notification currently exposes `UNRESOLVED` status/attempt history only and has no operator resolution endpoint. Do not manually reset either dispatch queue or mark a Notification delivered through direct database writes.

## Assess a backlog

1. Open an incident when an approved backlog/age alert fires; identify producer, consumer, event type, environment, and incident owner.
2. Use the deployed publisher, broker, and consumer dashboards or supported read-only tools to establish queue depth, oldest-event age, publish/consume rates, retry counts, and dead-letter counts.
3. Compare the signals with the approved service-specific thresholds. Do not invent a threshold or infer that a growing queue is safe.
4. Inspect sanitized error categories and correlation/event IDs. Do not copy payloads containing credentials or protected PII into incident notes.
5. Check producer database health, publisher health, broker availability, consumer readiness, schema compatibility, and recent deployments/configuration changes.

## Local/dev startup

1. Start the local broker with `docker compose --env-file deploy/local/.env -f deploy/local/docker-compose.yml up -d kafka`.
2. Run Transfer Service and Notification Service with the `local` profile; both use `KAFKA_BOOTSTRAP_SERVERS=localhost:9092` by default.
3. Configure the frontend server with `NOTIFICATION_API_BASE_URL=http://localhost:8088`.
4. The local Keycloak realm import includes the Notification audience mapper. If the realm already existed, add the same access-token audience mapper to the `core-banking-web` client and sign in again to get a new token.

## Restore normal delivery

1. Identify whether failure is transient, capacity-related, schema/validation-related, or an unknown financial outcome.
2. Correct the confirmed cause through the approved deployment/configuration process. For transient errors, allow the configured publisher retry policy to operate; do not create a second publisher or manually resend messages.
3. For permanent or poison-message failures, quarantine or dead-letter only through the implementation’s supported, audited operation and owner approval. Preserve the event identity and failure evidence.
4. Observe backlog age/depth, retry rate, and consumer outcomes until the owner-approved recovery criteria are met.

## Controlled replay

Replay is a separate approved operation, not a generic backlog-clearing action.

1. Obtain producer and consumer owner approval and, for financial events, approval from the relevant Transfer, Payment, or Ledger owner.
2. Select explicit event IDs and establish the expected business outcome from the authoritative service. Confirm event schema/version and whether the target consumer has already applied the event.
3. Verify that the consumer’s stable event ID/business idempotency key and unique processed marker are active and retained for the replay window.
4. Use only the deployed replay tool with an auditable operator identity, bounded selection, and a documented stop condition. Never edit payloads or reuse an event ID for a different operation.
5. Monitor each replayed event through publish, consume, and resulting business state. Stop on duplicate side effects, inconsistent outcomes, or renewed errors and escalate.
6. Record approvers, event IDs, reason, tool/run identifier, outcomes, and follow-up actions without recording sensitive payloads.

## Implementation prerequisites

- Production outbox publisher and broker-specific dashboards/tools; current Kafka broker and retry/DLT defaults are for local/dev only.
- Approved retry/backoff, quarantine/dead-letter, retention, replay authorization, and alert thresholds.
- Per-event idempotency and reconciliation evidence, plus a documented owner and stop condition.
- For Notification provider outcomes held as `UNRESOLVED`, a separately approved authenticated operator-resolution workflow is still required before safe recovery can be automated.

The event delivery principles and unresolved broker decisions are documented in [Event Contracts](../../specifications/api/EVENT-CONTRACTS.md).
