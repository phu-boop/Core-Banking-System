# Local Development Startup Checklist

**Status:** UNVERIFIED as a live environment checklist; these steps do not assert that any service is running. **Source review:** 2027-01-03.

## Runtime components

Start only the services required for the flow being tested:

- Backend service modules: Identity, Identity Provisioner, Party, Branch, Corporate, Account, Ledger, Transfer, Payment, Audit, Notification, API Docs, Reporting, and Cash.
- Frontends: Internet Banking (`3000`), Admin Portal (`3001`), and Teller Portal (`3002`).
- Local dependencies as needed: PostgreSQL, Keycloak, Kafka, Kafka UI, and Mailpit.
- `service-template` is scaffolding, not a runtime service.

The list is a module inventory, not a current health report. Cash requires its local service configuration and dependencies; its Deployment/Service manifest is absent from the repository's local Kubernetes overlay.

## Startup and verification

- [ ] Load the required local environment settings without committing secrets.
- [ ] Start required infrastructure services.
- [ ] Verify database connectivity and service-owned migrations for the selected flow.
- [ ] Verify Keycloak availability and the required local realm/client configuration.
- [ ] Verify Kafka connectivity only for flows that use the broker.
- [ ] Start the required backend services.
- [ ] Start the required frontend applications.
- [ ] Check each selected service's health/readiness endpoint.
- [ ] Verify authentication and authorization for the selected portal and user.
- [ ] Verify service-to-service dependencies and inspect service logs for errors.

Do not treat a successful process start as evidence of a live end-to-end business flow. Record test scope, environment, and results separately.
