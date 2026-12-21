# Implementation Plan: Notification Unread Badge

**Date**: 2026-12-21 | **Spec**: [phase-7-channels-operations](../../specs/phase-7-channels-operations/feature-spec.md#user-story-8---customer-sees-unread-notification-count)

## Summary

Add an unread count to the existing Notifications link in the authenticated workspace sidebar. Reuse the same-origin inbox API and count unread records in its maximum 100-item response; do not add a backend endpoint, polling loop, dependency, or financial-state behavior.

## Technical Context

**Language/Version**: TypeScript 5, JavaScript ES modules, Next.js 16 App Router  
**Primary Dependencies**: Existing Next.js, React, NextAuth session cookie, and notification API proxy  
**Storage**: No schema or persistence changes  
**Testing**: Existing Node.js `node:test` suite, ESLint, TypeScript check, and browser validation  
**Target Platform**: Existing authenticated frontend workspace  
**Performance Goals**: One inbox request when the badge mounts or refreshes; no periodic polling  
**Constraints**:
- Only render data returned by the caller-scoped authenticated inbox.
- Keep the access token server-side; the badge calls the existing same-origin proxy.
- Count `readAt === null` only among the up-to-100 records returned by the current API. This is not a total across older records outside that response.
- Hide the badge at zero and while the request is loading or unsuccessful; do not present an error as a zero count.
- Do not change notification persistence, authorization, transfer, account, or ledger behavior.

## Constitution Check

No `constitution.md` was found in the repository. The plan follows the existing architecture and frontend constraints: service-owned authorization remains authoritative, no cross-service data access is added, no financial state is modified, and the badge uses accessible text in addition to its visual count.

## Applied Guidelines

- **Core Banking frontend**: Reuse the authenticated workspace sidebar; preserve explicit loading and failure states; keep the token behind the same-origin proxy; support keyboard and assistive-technology access.
- **Design system and UI guidelines**: Use existing navigation styles and semantic status treatment; keep the badge compact, legible, and responsive.
- No technology-migration guideline matched this feature.

## Implementation Steps

### Phase 1: User Story 8 — Customer Sees Unread Notification Count (Priority: P2)

**Goal**: Show the authenticated user's unread count beside the Notifications navigation item and keep it consistent after marking an item read.

**Independent Test**: With mixed `readAt` values in the inbox response, verify the badge count, zero/error behavior, and refresh after a successful read.

#### Step 1.1: Add unread-count presentation logic

- **Requirements**: REQ-022, REQ-018
- **Design inputs**: Existing inbox response contract and the accepted decision to reuse the current inbox endpoint.
- **Description**: Add a small pure helper to count unread records and format the display as `1`–`99` or `99+`. The helper must count only records in the API response and must not interpret a failed request as an empty inbox. Add focused unit cases for mixed read states, zero, and the capped label.

#### Step 1.2: Create the client-side badge

- **Requirements**: REQ-022, REQ-018
- **Design inputs**: Existing `requestNotificationProxy` and authenticated NextAuth same-origin session.
- **Description**: Add a client component that requests up to 100 inbox records on mount, derives the unread count, and renders no badge for zero, loading, unauthorized, or unavailable states. Do not read or expose the bearer token in the browser.

#### Step 1.3: Integrate the badge into workspace navigation

- **Requirements**: REQ-022
- **Design inputs**: The existing shared `WorkspaceSidebar` and navigation entry for `/notifications`.
- **Description**: Render the badge only beside the Notifications navigation item. Add responsive styles in the existing stylesheet and an accessible label such as “3 thông báo chưa đọc”; preserve active-link and keyboard behavior across all pages using the shared sidebar.

#### Step 1.4: Refresh after read-state changes

- **Requirements**: REQ-022, REQ-018, REQ-019
- **Design inputs**: Existing mark-read flow in the notification inbox.
- **Description**: After a successful mark-read response, signal the mounted badge to refetch the inbox. Refresh on initial mount and when the page becomes visible; do not introduce periodic polling. A failed mark-read request must not decrement the badge.

#### Step 1.5: Validate the user journey

- **Requirements**: REQ-022, REQ-018
- **Design inputs**: Feature-spec acceptance scenarios and the existing frontend test scripts.
- **Description**: Run the focused Node tests, ESLint, and TypeScript check. In the authenticated browser, verify the badge on each workspace page, the zero/unavailable states, the `99+` presentation, and count refresh after marking an item read.

### Tasks

- [x] T001 [US8] [Plan:1.1] Add pure unread-count and label helpers in `frontend/src/lib/notification-api-core.mjs`, declare them in `frontend/src/lib/notification-api-core.d.mts`, and cover mixed read states, zero, and `99+` in `frontend/test/notification-api.test.mjs`.
- [x] T002 [US8] [Plan:1.2] Create `NotificationUnreadBadge` in `frontend/src/components/notification-unread-badge.tsx`; fetch up to 100 items through `requestNotificationProxy` and hide the badge while loading or on error.
- [x] T003 [US8] [Plan:1.3] Render the badge only on the Notifications link in `frontend/src/components/workspace-sidebar.tsx` and add accessible, responsive badge styles in `frontend/src/app/globals.css`.
- [x] T004 [US8] [Plan:1.4] Signal successful read-state changes from `frontend/src/app/notifications/notification-inbox.tsx` and refresh the badge after that signal and when the page becomes visible.
- [x] T005 [US8] [Plan:1.5] Run the frontend test suite, ESLint, and TypeScript checks.
- [x] T006 [US8] [Plan:1.5] Verify authenticated badge, zero, unavailable, cap, and mark-read behavior in the browser.

## Project Structure

```text
frontend/
  src/
    components/
      notification-unread-badge.tsx       # New client badge
      workspace-sidebar.tsx               # Render badge on Notifications link
    app/
      globals.css                         # Badge presentation and responsive styles
      notifications/
        notification-inbox.tsx            # Signal successful read-state change
    lib/
      notification-api-core.mjs           # Pure unread count/label helpers
      notification-api-core.d.mts         # Helper declarations
  test/
    notification-api.test.mjs             # Count/label regression cases
```

## Testing Strategy

- **App type**: Mixed server-rendered pages and client-side interaction.
- **Critical user journeys**:
  1. Authenticated user with unread inbox items sees a count beside Notifications.
  2. Zero unread items hides the badge.
  3. Loading, unauthorized, and unavailable states never display a false zero.
  4. A successful mark-read action refreshes the count; a failed action does not decrement it.
  5. Counts above 99 display `99+`; counting is explicitly bounded to the API's 100 returned records.
- **Validation**: `npm test -- test/notification-api.test.mjs`, ESLint on changed files, `npx tsc --noEmit`, then manual browser checks with an authenticated test user.
- **Environment requirements**: Existing frontend, Notification Service, and a test user with inbox data.
- **Known gap**: Notifications older than the 100 records returned by the existing endpoint are not included in the badge. A future requirement for an exact all-time unread count would need a separate count API.
- **Acceptance criteria**: All feature-spec Story 8 scenarios pass without exposing another user's data or changing financial state.
- **Validation review**: Confirm there is no raw token in client code/logs, no badge rendered as zero for errors, and no new backend or database behavior.

## Dependencies and Execution Order

Tasks are sequential: helper and tests → client badge → sidebar integration → read-state refresh → automated validation → authenticated browser validation. There are no backend prerequisites or parallel work items.

## Requirement Mapping

| REQ ID | Description | Plan Items | Implementation Evidence |
|--------|-------------|------------|------------------------|
| REQ-018 | Inbox reads and read-state changes are authenticated and recipient-scoped. | 1.1, 1.2, 1.4, 1.5 | Existing same-origin proxy usage in `notification-unread-badge.tsx`; browser validation of unauthorized and recipient-scoped behavior. |
| REQ-019 | Notification handling must not modify financial state. | 1.4 | `notification-inbox.tsx` only refreshes presentation after the existing mark-read operation; no transfer/account/ledger writes. |
| REQ-022 | Show an inbox-derived unread count in workspace navigation, bounded to 100 returned items. | 1.1–1.5 | `notification-unread-badge.tsx`, `workspace-sidebar.tsx`, `globals.css`, and focused tests. |

> Scope note: This feature plan covers the new Story 8 and the directly related REQ-018/REQ-019 constraints only. Other Phase 7 requirements remain outside this plan.
