## [002-legacy-blocked-placeholders] Verified existing legacy placeholder replacement
- The legacy navigation has no unavailable roadmap entries and exposes only overview, user directory, accounts, retail internal transfer, and notifications.
- The dashboard uses only verified route links, keeps transaction history as an honest unintegrated empty state, and does not expose disabled finance actions.
- Existing Account, Transfer, Notification, and Identity behavior remained unchanged and passed the complete frontend test suite.
- Verification passed: 65 frontend tests, ESLint, and a mock-URL production build.
- Learnings consumed: [frontend/verified-dashboard-links]
