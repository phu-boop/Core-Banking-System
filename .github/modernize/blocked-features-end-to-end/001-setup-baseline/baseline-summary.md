# Baseline Summary: 001-setup-baseline

## Snapshot

Source snapshot: `/tmp/core-bank-baseline-001-setup-20261222194930`

Captured source areas: `frontend/`, `services/`, `pom.xml`, `banking/`, `mvnw`, `mvnw.cmd`, and `deploy/local/keycloak/` fixture data.

## Module Scoping

- `frontend/`: in scope. It owns legacy and three channel HTTP boundaries and same-origin API proxies.
- `services/`: in scope for blocked feature/API dependency behavior. Existing Account, Transfer, Notification, Identity, Party, Corporate, Ledger, Audit, and Reporting contracts are cataloged.
- `deploy/local/keycloak/`: in scope only as mock realm/configuration fixture evidence.

## Entry-Point Inventory

The frozen spec inventories 18 external boundaries, including legacy dashboard/navigation, Corporate, transaction history, Admin and Teller feature routes, account/identity/transfer/notification/directory proxies, corporate transfer, customer/Teller history/cash, audit search, and operations health.

## Existing Test Inventory

- Frontend Node tests: 65 snapshot runtime tests passed 65/65, including route navigation, account, identity, transfer, notification, Keycloak, and secure URL behavior.
- Java integration tests exist for Account, Identity, Party, Corporate, Ledger, Branch, Audit, Notification, Payment, and Provisioning boundaries.
- The existing provisioning integration test is still known to have a fixture count mismatch and was not treated as a baseline pass.

## Frozen Output

- `frontend/test/test-cases/test-cases.md`
- `frontend/test/test-cases/infra-decision-table.md`
- `frontend/test/test-cases/testdata/baseline-fixtures.json`
- `frontend/test/test-cases/testdata/inputs/unauthenticated-request.json`
- `frontend/test/test-cases/testdata/inputs/internal-transfer-request.json`
- `frontend/test/test-cases/testdata/expectations/login-response.json`
- `frontend/test/test-cases/testdata/expectations/blocked-feature-response.json`

## Counts

- Behavioral scenarios: 35
- Happy-path/boundary/special-input: 16
- Failure/blocked: 19
- Snapshot frontend runtime tests: 65 passed, 0 failed

## Freeze Validation

The required ID, category, entry-point, trigger, precondition, expected response, resource verification, negative verification, and data-reference fields were validated before freezing. No test code was generated in this phase.
