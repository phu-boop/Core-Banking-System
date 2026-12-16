# Phase 7 Spec-Level Research

## Approved scoped extension: TransferFailed in-app notification

- **Status**: Approved for implementation in this Phase 7 extension.
- **Scope**: Kafka is selected only for the Transfer-to-Notification `TransferFailed` flow. The MVP recipient is the initiating Identity user; the channel is the authenticated in-app inbox; consumers use versioned JSON and REST refresh.
- **Local operations**: One-node KRaft broker in Docker Compose. Consumer retries are bounded at 10 attempts with exponential backoff from 1 second to 60 seconds before dead-lettering. These are development defaults only.
- **Still OPEN**: Production Kafka provider/topology, ACL/secret provisioning, broker/topic retention, production retry/DLQ policy, notification retention, and any email/SMS provider/contact/consent policy.
- **Safety boundary**: Only a definite terminal Ledger rejection can produce `TransferFailed`. Timeouts, 5xx ambiguity and `PROCESSING` must not notify. Transfer status plus its outbox event share one database transaction; Notification processed-event dedupe and inbox creation share another.
- **Recipient contract**: Persist the initiating `userId` obtained from the Identity principal at submission. Do not infer all users in the account's Party are recipients.

## Decision: Keep Phase 7 provider-neutral

- **Status**: APPROVED boundary
- **Rationale**: API Gateway, event broker and notification provider remain OPEN. The implementation slice must preserve service-owned authorization and durable domain behavior without inventing their technology or delivery semantics.
- **Alternatives considered**:
  - Coupling Notification/Audit/Reporting to a named broker or provider - rejected.
  - Moving authorization only to a future gateway - rejected.
  - Making Reporting an authoritative balance source - rejected.

## Open clarification: notification provider

- **Decision**: Deferred.
- **Rationale**: Provider/recipient/PII contracts must be selected and approved before executable external delivery.
- **Plan impact**: Implement provider-independent Notification and delivery-attempt boundaries with mock/sandbox tests first.

## Open clarification: event broker

- **Decision**: Deferred.
- **Rationale**: Kafka vs RabbitMQ and broker-specific retry/dead-letter behavior remain unresolved.
- **Plan impact**: Implement durable outbox and consumer idempotency abstractions, but do not add a broker dependency in the first slice.

The earlier provider-neutral decision remains applicable to Audit/Reporting and other event flows. It is superseded only for the approved TransferFailed notification extension above.

## Open clarification: API Gateway

- **Decision**: Deferred.
- **Rationale**: Gateway selection affects deployment routing only; it must not replace in-service authorization.
- **Plan impact**: Expose service-level REST contracts and test authorization locally before gateway selection.
