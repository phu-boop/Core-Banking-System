# Operations Documentation

These documents distinguish source/configuration evidence from live operational verification. Proposed procedures do not imply that a production environment or rehearsal exists.

| Area | Documents |
|---|---|
| CI/CD | [CI/CD architecture and pipeline documents](./ci-cd/README.md) |
| Kubernetes | [Kubernetes implementation and local-cluster documents](./kubernetes/README.md) |
| Database | [Database migration strategy](./database/database-migration-strategy.md) |
| Runbooks | [Alert response](./runbooks/ALERT_RESPONSE.md), [service recovery](./runbooks/SERVICE_RECOVERY.md), [outbox operations](./runbooks/OUTBOX_OPERATIONS.md), [backup/restore rehearsal](./runbooks/BACKUP_RESTORE_REHEARSAL.md), [rollback rehearsal](./runbooks/ROLLBACK_REHEARSAL.md), [DR/dependency smoke tests](./runbooks/DR_DEPENDENCY_SMOKE_TEST_PLAN.md), [local Kubernetes operations](./runbooks/local-kubernetes.md) |
| Registers | [Ports and services](./ports-and-services.md), [operational targets](./OPERATIONAL_TARGETS.md) |

Historical CI/CD and Kubernetes audits are in [reports/archive](../reports/archive/README.md).
