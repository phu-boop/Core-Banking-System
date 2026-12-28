-- ============================================================
-- V19: Relax party/decision constraints for SELF_REGISTRATION
--
-- V14 designed both constraints around the staff-assisted workflow:
--   upr_new_customer_party: NEW_CUSTOMER rows may defer party_id,
--                           LINK_EXISTING_PARTY must carry party_id.
--   upr_decision_pair:      non-terminal statuses that advance the
--                           lifecycle require an APPROVE decision row.
--
-- SELF_REGISTRATION defers BOTH: the Party is created by the apply saga
-- after OTP verification (no party_id at submission), and the approval
-- role is replaced by OTP verification (no decision/decided_by columns).
-- This migration widens exactly those two cases and leaves the
-- staff-assisted semantics untouched.
-- ============================================================

ALTER TABLE identity_schema.user_provisioning_request
    DROP CONSTRAINT IF EXISTS upr_new_customer_party;

ALTER TABLE identity_schema.user_provisioning_request
    ADD CONSTRAINT upr_new_customer_party CHECK (
        request_type IN ('NEW_CUSTOMER', 'SELF_REGISTRATION')
        OR party_id IS NOT NULL
    );

ALTER TABLE identity_schema.user_provisioning_request
    DROP CONSTRAINT IF EXISTS upr_decision_pair;

ALTER TABLE identity_schema.user_provisioning_request
    ADD CONSTRAINT upr_decision_pair CHECK (
        (status = 'PENDING_APPROVAL' AND decision IS NULL
            AND decided_by_user_id IS NULL)
     OR (request_type = 'SELF_REGISTRATION' AND status IN (
             'PENDING_OTP_VERIFICATION', 'OTP_VERIFIED', 'PARTIAL',
             'READY_TO_ACTIVATE', 'COMPLETED', 'REJECTED')
         AND decision IS NULL AND decided_by_user_id IS NULL)
     OR (request_type <> 'SELF_REGISTRATION' AND status IN (
             'APPROVED', 'PARTIAL', 'READY_TO_ACTIVATE', 'COMPLETED',
             'OTP_VERIFIED')
         AND decision = 'APPROVE' AND decided_by_user_id IS NOT NULL)
     OR (status = 'REJECTED'
         AND decision = 'REJECT' AND decided_by_user_id IS NOT NULL)
     OR (status = 'CANCELLED')
    );
