# Payment Service

Provider-neutral interbank Payment boundary.

## Scope

- Persists external payment submissions and outcome history in `payment_schema`.
- Supports `PENDING_SUBMISSION`, `UNRESOLVED`, `SETTLED`, and `FAILED` states.
- `POST /internal/payments` commits the payment, idempotency record, audit row, and provider-dispatch intent together. It returns `PENDING_SUBMISSION`; a scheduled worker calls the provider outside the database transaction.
- Provider timeout, worker crash/lease expiry, or an invalid provider response becomes `UNRESOLVED`. Such submissions are held for reconciliation and are not automatically resubmitted. `POST /internal/payments/{paymentId}/reconcile` queries the provider; verified terminal outcomes complete the dispatch record.
- The worker is enabled by default. `PAYMENT_OUTBOX_ENABLED`, `PAYMENT_OUTBOX_POLL_DELAY_MS`, and `PAYMENT_OUTBOX_LEASE_DURATION_MS` configure it.
- No production provider protocol, Ledger posting, settlement finality, reversal, or operator replay policy is implemented.

## Verification

```bash
./mvnw -f services/payment-service/pom.xml verify
```
