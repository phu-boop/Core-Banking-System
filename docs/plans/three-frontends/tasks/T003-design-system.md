# T003 — Establish shared banking design system

**Plan item:** 1.3 · **Requirements:** REQ-003 · **Priority:** P1

## Objective
Keep one professional visual language while preserving distinct customer, administrator, and teller workflows.

## Sequence
1. Review the existing legacy frontend style and current shared UI before adding components or tokens.
2. Define/reuse typography, spacing, colors, focus, status, form, table, notification, and financial amount patterns.
3. Verify shell navigation, page heading, responsive behavior, loading/empty/error/blocked states, and small-screen navigation.
4. Apply semantic HTML, labels, keyboard access, visible focus, contrast, and screen-reader status announcements.
5. Avoid introducing a new dependency unless existing components cannot meet a documented need.

## Acceptance
- App shells look related but are not duplicate dashboards.
- Forms, tables, badges, cards, and blocked states use consistent tokens and keyboard-accessible controls.
- VND and other amounts use explicit currency semantics; posted and available balances are visually distinct.
- Responsive and accessibility checks are recorded for all apps.
