# Registration UI Analysis Report

**Branch**: `modernize/java-20261222124829`  
**Date**: 2026-12-24  
**Investigator**: Planning agent (read-only)

---

## Summary

**Self-registration for customers on internet-banking does not exist and is explicitly out of scope for Phase 1.** The user registration system that *has been built* is a **staff-assisted onboarding workflow** running on the teller-portal and admin-portal, not on internet-banking. The backend (`UserProvisioningController` at `/internal/v1/user-provisioning/**`), DB migrations (V14–V16), frontend pages, and BFF routes for this staff-assisted flow are all implemented and committed. The only missing piece right now is **Sonner toast integration in teller-portal and admin-portal**.

Self-registration (Phase 2) — where a customer opens internet-banking and registers themselves — requires eKYC/OTP integration, rate limiting, and a new `/register` page on internet-banking, none of which exist yet.

---

## 1. What Registration-Related UI Currently Exists

### Internet-banking pages (all routes under `frontend/apps/internet-banking/src/app/`)

| Route | File | Purpose |
|---|---|---|
| `/` | `page.tsx` | Dashboard (requires auth; redirects to `/login` if no session) |
| `/login` | `login/page.tsx` | Login via Keycloak (single button: "Tiếp tục với Keycloak") |
| `/transfers/internal` | `transfers/internal/page.tsx` | Internal transfer form |
| `/transfers/[transferId]` | `transfers/[transferId]/page.tsx` | Transfer status |
| `/transactions` | `transactions/page.tsx` | Transaction history (blocked — backend not ready) |
| `/notifications` | `notifications/page.tsx` | Notification inbox |
| `/notifications/[notificationId]` | `notifications/[notificationId]/page.tsx` | Notification detail |
| `/corporate` | `corporate/page.tsx` | Corporate banking (blocked — backend partially implemented) |
| `/unauthorized` | `unauthorized/page.tsx` | 401 error page |
| `/forbidden` | `forbidden/page.tsx` | 403 error page |

**There is no `/register`, `/signup`, `/dang-ky`, or any self-registration route.** No page exists for user creation on internet-banking.

### Login page — `frontend/apps/internet-banking/src/app/login/page.tsx`

The login page contains:
- A single form with one button: **"Tiếp tục với Keycloak"** (server action calling `signIn("keycloak", { redirectTo: "/" })`).
- An error display if `?error=` is in the URL.
- **No "Register", "Create account", or "Đăng ký" link anywhere.**

Unauthenticated access to any page (home, transfers, notifications) triggers `redirect("/login")`. The login page itself redirects authenticated users to `/`.

### Internet-banking BFF API routes (`frontend/apps/internet-banking/src/app/api/`)

| Route file | Method | Purpose |
|---|---|---|
| `api/auth/[...nextauth]/route.ts` | GET, POST | NextAuth Keycloak OIDC handler |
| `api/transfers/internal/route.ts` | POST | Submit internal transfer |
| `api/transfers/internal/[transferId]/route.ts` | GET | Get transfer status |
| `api/transfers/internal/[transferId]/reconcile/route.ts` | POST | Reconcile transfer |
| `api/notifications/route.ts` | GET | Fetch notifications |
| `api/notifications/[notificationId]/read/route.ts` | POST | Mark notification read |

**No BFF route under `api/` calls the provisioner for registration.** There is no `/api/register`, `/api/users`, or similar.

---

## 2. What Backend APIs Exist for Self-Registration

### No public registration endpoint exists

No controller in `identity-provisioner` (or any service) exposes a public, unauthenticated registration endpoint. All provisioning endpoints require a valid JWT.

### Staff-assisted provisioning endpoints — implemented

`UserProvisioningController` at `services/identity-provisioner/src/main/java/com/banking/platform/identityprovisioner/web/UserProvisioningController.java` exposes these **internal** endpoints:

| Endpoint | Auth | Who calls it |
|---|---|---|
| `POST /internal/v1/user-provisioning/requests` | JWT + Identity grant `user-provisioning:request` scope `BRANCH` | Teller/RM (via teller-portal BFF) |
| `GET /internal/v1/user-provisioning/requests/{id}` | JWT + read grant or operator/approver role | Teller, manager, operator |
| `GET /internal/v1/user-provisioning/requests?branchId=` | JWT + read grant scope `BRANCH` | Teller, manager |
| `POST /internal/v1/user-provisioning/requests/{id}/decisions` | JWT + `user-provisioning:approve` grant scope `BRANCH` | Branch manager (admin-portal BFF) |
| `POST /internal/v1/user-provisioning/requests/{id}/apply` | `@PreAuthorize("operator")` + active Identity mapping | IAM operator (admin-portal BFF) |
| `POST /internal/v1/user-provisioning/requests/{id}/activate` | `@PreAuthorize("operator")` + active Identity mapping | IAM operator (admin-portal BFF) |

These are **not** accessible from the internet-banking app. They are "internal" (port 8084, internal network) and require role or Identity grant checks that retail customers cannot satisfy.

### Teller-portal BFF routes — implemented

| BFF route | Method | Backend call |
|---|---|---|
| `teller-portal/src/app/api/user-provisioning/requests/route.ts` | GET + POST | `GET /internal/v1/user-provisioning/requests`, `POST /internal/v1/user-provisioning/requests` |
| `teller-portal/src/app/api/user-provisioning/requests/[requestId]/route.ts` | GET | `GET /internal/v1/user-provisioning/requests/{id}` |

### Admin-portal BFF routes — implemented

| BFF route | Method | Backend call |
|---|---|---|
| `admin-portal/src/app/api/user-provisioning/requests/route.ts` | GET | List requests |
| `admin-portal/src/app/api/user-provisioning/requests/[requestId]/route.ts` | GET | Get detail |
| `admin-portal/src/app/api/user-provisioning/requests/[requestId]/decisions/route.ts` | POST | Approve/reject |
| `admin-portal/src/app/api/user-provisioning/requests/[requestId]/apply/route.ts` | POST | Apply (create Keycloak user + Party + mapping) |
| `admin-portal/src/app/api/user-provisioning/requests/[requestId]/activate/route.ts` | POST | Enable Keycloak user |

---

## 3. What the Feature Spec Says About Self-Registration Scope

### Section 3.2 — Out of scope for Phase 1

The spec explicitly lists as out of scope:

> **Self-registration/eKYC** cho khách tự tạo user (đưa sang Phase 2; cần tích hợp eKYC/OTP/consent và rate limiting).

Self-registration is **definitively Phase 2 / out of scope for Phase 1.** This is not an ambiguity.

### Section 9.7 — Phase 2 self-registration

The spec describes the intended Phase 2 flow as a sequence:

```
Customer → BFF → eKYC/OTP Provider → identity-provisioner → (Party, Keycloak, Identity mapping)
```

Steps:
1. Customer submits CCCD, OTP, consent on an internet-banking registration page.
2. BFF calls an eKYC/OTP provider to verify identity and get a reference.
3. BFF calls `identity-provisioner` to create a self-registration request (eKYC reference included).
4. Provisioner creates Party, Keycloak user (disabled), identity mapping, role `RETAIL_CUSTOMER SELF`.
5. Provisioner enables Keycloak user after customer verifies/changes password.

The spec explicitly notes: *"Phase 2 chưa triển khai; cần rate limiting, chống trùng CCCD/email, consent, audit, và tích hợp eKYC thật."*

---

## 4. What Phase 2 Self-Registration Would Require on the Backend

### New endpoints needed in identity-provisioner

The existing workflow endpoints (`/decisions`, `/apply`, `/activate`) are designed for staff. Phase 2 needs at minimum:

1. `POST /v1/user-provisioning/self-registration` (public, unauthenticated or with eKYC token) — a new endpoint distinct from the internal staff workflow. This endpoint would:
   - Accept CCCD hash, name, email, phone, eKYC reference, OTP reference, consent flag.
   - Validate the eKYC reference with the external provider (synchronous or callback).
   - Run the same saga: Party → Keycloak disabled user → identity mapping → role `RETAIL_CUSTOMER SELF`.
   - Return a registration token or redirect to password-setup.

2. A confirmation/activation step — either a callback from the eKYC provider or a one-time link sent by email/SMS.

3. Rate-limiting middleware or a separate rate-limiting facade in front of the public endpoint.

### External integrations referenced in the spec

The spec names (section 9.7 and risk table):
- **eKYC provider** — verify CCCD identity (Thông tư 17/2024/TT-NHNN requires identity verification for account opening). No specific vendor is named. Needs an interface analogous to `UserProvisioningBranchClient`.
- **OTP/SMS provider** — send and verify OTP. No existing integration in the codebase.
- **Email/invitation** — not currently implemented; `RetailSeedService` does not send email.
- **Rate limiting** — no rate limiting exists anywhere in the current codebase (not in the BFF, not in the provisioner).

No integration client, interface, or stub for eKYC or OTP exists in the codebase. There are no TODOs or placeholder comments referencing Phase 2 self-registration in any Java source file.

### New DB tables / migrations needed

The existing V14 schema (`user_provisioning_request`) does not support a self-registration request type. Phase 2 would require at minimum:

1. A new `request_type` value `SELF_REGISTRATION` in `user_provisioning_request.request_type` CHECK constraint (migration needed).
2. A new `ekyc_reference` column (or the existing `kyc_reference` repurposed) with eKYC provider response.
3. A `self_registration_token` or `activation_token` table for one-time email/SMS links.
4. Possibly a separate `user_self_registration_request` table if the workflow state machine differs significantly from staff-assisted.

### Stubs or TODOs for future self-registration

**None found.** A grep of all Java files in `identity-provisioner` for `TODO`, `FIXME`, `self.regist`, `eKYC`, and `Phase 2` returned no results. The codebase has no placeholder code anticipating Phase 2 self-registration.

---

## 5. What Phase 2 Self-Registration Would Require on the Frontend (internet-banking)

### New pages / flows

| Route | Purpose |
|---|---|
| `/register` | Landing page: form for CCCD, name, email, phone number, consent checkbox |
| `/register/verify-otp` | OTP entry after SMS/email sent |
| `/register/set-password` | Redirect from Keycloak `UPDATE_PASSWORD` required action |
| `/register/complete` | Success screen with instructions for first login |

None of these pages exist. The login page has no link to any of them.

### New BFF routes needed

| BFF route | Method | Purpose |
|---|---|---|
| `api/register/route.ts` | POST | Submit registration form → call provisioner self-registration endpoint |
| `api/register/verify/route.ts` | POST | Verify OTP → call provisioner or eKYC provider |
| `api/register/status/[token]/route.ts` | GET | Poll registration status (optional) |

### New components needed

- `components/register-form.tsx` — multi-step form (personal info → OTP → confirmation).
- `components/otp-input.tsx` — OTP entry component.
- `components/registration-success.tsx` — post-registration screen.

The existing `InternetBankingShell` component (navigation shell) requires an authenticated session. Registration pages must render **outside** the shell (similar to the current `/login` page which renders its own standalone `<main>` without the shell).

### Interaction with existing NextAuth/Keycloak session flow

The current flow:
1. User visits any page → session checked via `auth()` → redirect to `/login`.
2. `/login` calls `signIn("keycloak", ...)` → Keycloak OIDC PKCE flow → `auth.ts` callback stores `access_token` in JWT cookie → redirect to `/`.

Phase 2 self-registration would work **outside** this session flow during the registration itself:
- Registration pages must be excluded from the redirect-to-login logic (they should be reachable without a session).
- After the provisioner creates and activates the Keycloak user, the customer must log in normally via the existing `/login` → Keycloak flow.
- The `UPDATE_PASSWORD` required action in Keycloak means the first login will trigger a Keycloak-managed password change screen (Keycloak handles this redirect internally; no custom Next.js page is needed unless a custom Keycloak theme is used).

No changes to `auth.ts` are required for Phase 2, but the Next.js middleware or per-page redirect logic must whitelist `/register/**` routes from the authenticated-only guard.

---

## 6. Gap Summary

### What is missing for a customer to self-register on internet-banking

| Layer | Missing |
|---|---|
| **Internet-banking UI** | `/register` page, `/register/verify-otp`, `/register/set-password`, `/register/complete` pages; no link on login page |
| **Internet-banking BFF** | `/api/register` and `/api/register/verify` route handlers |
| **Identity-provisioner backend** | A public `POST /v1/user-provisioning/self-registration` endpoint; eKYC client interface + stub; OTP client interface + stub; rate-limiting |
| **DB migrations** | `SELF_REGISTRATION` request type; activation token table |
| **External integrations** | eKYC provider, OTP/SMS provider (no contract, no client, no config) |
| **Keycloak config** | No custom registration flow in realm; no Keycloak extension for OTP verification |

### Minimum viable registration flow for Phase 2 (without full eKYC)

A simplified "Phase 2 lite" that skips live eKYC (for internal testing or low-risk pilot) could work as:

1. **Internet-banking `/register` page** — customer enters: full name, national ID number, email, phone.
2. **BFF `POST /api/register`** — sends the form data + a generated `requestId` to the provisioner.
3. **Provisioner `POST /v1/user-provisioning/self-registration`** — validates no duplicate email/national ID; creates Party (`NEW_CUSTOMER`); creates Keycloak user disabled + `UPDATE_PASSWORD`; inserts `user_identity` mapping + `RETAIL_CUSTOMER SELF` role assignment; records `kyc_reference` = "MANUAL_REVIEW_PENDING" or similar.
4. **Email/SMS step** — provisioner (or a separate notification service) sends a one-time activation link or OTP to the customer's email/phone.
5. **Internet-banking `/register/verify-otp`** — customer enters OTP; BFF verifies with provisioner; provisioner enables Keycloak user.
6. **Customer logs in** via existing `/login` → Keycloak flow; first login triggers `UPDATE_PASSWORD`.

The provisioner already has the saga infrastructure (Party → Keycloak → mapping → role). The main additions are: (a) a new public endpoint that skips the branch-grant/maker-checker checks, (b) an OTP generation and verification mechanism (even a simple one-time token stored in DB), and (c) the internet-banking registration pages.

This simplified flow can be built without an external eKYC provider. The `kyc_reference` field would hold a placeholder value (e.g., the customer-submitted national ID hash) that operations staff review asynchronously. This matches the spirit of the spec's Phase 2 diagram, just without the synchronous eKYC verification step.

---

## Conclusions and Recommendations

1. **Self-registration is Phase 2 — this is deliberate, not an oversight.** The spec explicitly defers it pending eKYC/OTP integration. No work was started for it.

2. **The existing staff-assisted registration UI (teller-portal + admin-portal) is essentially complete.** Backend, migrations, BFF routes, and pages are all committed. The only open item there is Sonner toast integration (see `user-provisioning-readiness.md`).

3. **To implement Phase 2 self-registration, the minimum work is:**
   - Backend: 1 new endpoint in `identity-provisioner` + OTP/email client interface + stub + rate limiting.
   - DB: 1 migration for `SELF_REGISTRATION` request type + activation token table.
   - Frontend: 3–4 new pages in internet-banking + 2 BFF routes + registration form component.
   - Keycloak: no config changes required (the disabled-user + `UPDATE_PASSWORD` pattern is already in place).

4. **The login page should not get a "Register" link until Phase 2 is fully ready.** Adding a premature link to a non-existent page would break the UX. The link should be added in the same commit that implements the `/register` page.

5. **No eKYC or OTP provider is specified in the spec or codebase.** Before Phase 2 begins, the team must decide on a provider and define the contract (or confirm that the simplified "MANUAL_REVIEW" flow described above is acceptable for the pilot).
