# Core Banking System – Development Run Checklist

## 1. Backend – Java / Spring Boot

- [x] 1. Identity Service
- [x] 2. Identity Provisioner
- [x] 3. Party Service
- [x] 4. Branch Service
- [x] 5. Corporate Service
- [x] 6. Account Service
- [x] 7. Ledger Service
- [x] 8. Transfer Service
- [x] 9. Payment Service
- [x] 10. Audit Service
- [x] 11. Notification Service
- [x] 12. API Docs Service
- [x] 13. Reporting Service

## 2. Frontend – Next.js Applications

- [ ] 1. Internet Banking — `http://localhost:3000`
- [ ] 2. Admin Portal — `http://localhost:3001`
- [ ] 3. Teller Portal — `http://localhost:3002`

## 3. Infrastructure / Dependencies

- [ ] PostgreSQL
- [ ] Keycloak
- [ ] Kafka
- [ ] Kafka UI
- [ ] Mailpit

## 4. Development Startup Checklist

- [ ] Start infrastructure services.
- [ ] Verify database connectivity.
- [ ] Verify Keycloak availability.
- [ ] Verify Kafka connectivity.
- [ ] Run required backend services.
- [ ] Run frontend applications.
- [ ] Verify service health endpoints.
- [ ] Verify frontend authentication.
- [ ] Verify communication between services.

## 5. Summary

| Category | Total |
|---|---:|
| Backend Java Services | 13 |
| Frontend Next.js Apps | 3 |
| Infrastructure Components | 5 |
| **Total Components** | **21** |

> Note: `service-template` is excluded because it is a development template, not a runtime service.
