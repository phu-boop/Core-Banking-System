# T013 — Admin Portal overview

**Plan item:** 3.1 · **Requirements:** REQ-013 · **Priority:** P1 · **Route:** `/`

## Objective
Provide an Admin-specific landing page that summarizes verified capabilities without suggesting that UI access grants administrative authority.

## Sequence
1. Verify Admin OIDC client/session and capability statuses.
2. Present navigation and clear per-capability states/blockers using real backend/deployment status only.
3. Avoid role claims or operational metrics unless returned by an authorized API.
4. Link each capability to its own detailed route and explain unavailable services safely.
5. Test protected access, empty/error state, keyboard navigation, and responsive layout.

## Acceptance
- Overview uses no fake user, service-health, branch, or account data.
- Navigation labels do not imply permissions.
- Backend authorization remains the sole authority.
