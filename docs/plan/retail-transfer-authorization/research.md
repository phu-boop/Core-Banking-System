# Research — Retail Internal Transfer Authorization

## Resolved constraints

1. **Internal transfer is in MVP scope.**
   - `docs/adr/ADR-005-vnd-only.md`
   - `docs/adr/ADR-006-internal-and-interbank-transfer.md`
   - `docs/domain/BUSINESS-RULES.md`

2. **Ledger is the authoritative financial record and balance source.**
   - Account Service may expose account lifecycle and ownership.
   - Ledger owns available/posted balance semantics.
   - Redis or Reporting may not replace Ledger as balance source.
   - `docs/architecture/EVENT-CONTRACTS.md`
   - `docs/database/ERD.md`

3. **The implementation must remain in the first REST communication slice.**
   - Service-to-service communication uses REST.
   - Direct cross-schema SQL and cross-schema foreign keys are prohibited.
   - `docs/adr/ADR-012-phase-2-identity-party-corporate-branch.md`
   - `docs/adr/ADR-004-shared-postgresql-schema-per-service.md`

4. **Customer retail authorization must fail closed.**
   - Identity is the source of effective grants.
   - The resource-owning Account/Transfer service validates resource ownership.
   - ADR-013 explicitly marks only account reads as already fully migrated.
   - This feature requires extending the Identity-authoritative pattern to retail transfer submit/read, subject to publishing an effective `transfer:submit` or documented equivalent permission.

## Resolved implementation assumptions

1. **Minimum available balance policy for the MVP**
   - **PROPOSED, requiring owner confirmation:** reject a debit if the source account's posted Ledger balance minus the debit would be below zero.
   - No overdraft, line of credit or reserved-balance model is assumed.
   - Limits, fees and business-day cutoff remain OPEN and are excluded from this slice.

2. **Funds check and posting**
   - A Transfer-side balance read is not the final control.
   - Ledger must perform the funds check and journal insertion in one database transaction.
   - Concurrent posts to the same source account must serialize or use an equivalent concurrency-safe rule that prevents double spending.

3. **Ambiguous outcome**
   - Ledger timeout or HTTP failure is `PROCESSING`, not confirmed failure.
   - A later reconcile operation must query Ledger by the immutable operation key.
   - If Ledger reports the journal, the transfer becomes `SETTLED`; if no journal exists and the retry window is exhausted, product policy still needs approval before exposing `FAILED`.

4. **Scope**
   - This plan covers retail internal transfer only.
   - Corporate transfer execution, interbank settlement, reversal, fees and transaction limits are not in scope.

## Open decisions requiring owner approval

| Topic | Proposed default | Blocking? |
|---|---|---|
| Retail permission code | `transfer:submit` with `SELF` scope | Yes for Identity-authoritative submission |
| Source balance rule | No overdraft; debit must not make posted balance negative | Yes |
| Concurrency policy | Ledger transaction/row-level serialization | No; recommended implementation |
| Reconcile retry window | Use existing operation key and persisted transfer state; final timeout policy must be owner-approved | Yes before production |
| Internal account/transfer endpoint audience | Dedicated service audience and machine role per ADR-014 | Yes for deployment |

## Missing feature-spec evidence

There is no dedicated feature specification or `REQ-XXX` checklist for Retail Transfer authorization in `docs/specs`. This plan therefore normalizes the accepted requirements in `Phase 3`, `Phase 4`, API Contracts, Business Rules and ADR-012/013/014 into `REQ-RT-*` IDs. These normalized requirements must be owner-reviewed before implementation starts.
