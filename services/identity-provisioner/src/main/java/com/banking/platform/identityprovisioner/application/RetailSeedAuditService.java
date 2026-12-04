package com.banking.platform.identityprovisioner.application;

import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository;
import com.banking.platform.identityprovisioner.application.port.out.RetailSeedStore;
import com.banking.platform.identityprovisioner.application.port.out.RetailSeedStore.RetailSeedRun;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RetailSeedAuditService {
    private final RetailSeedStore store;
    private final ProvisioningRepository provisioningRepository;

    public RetailSeedAuditService(
            RetailSeedStore store, ProvisioningRepository provisioningRepository) {
        this.store = store;
        this.provisioningRepository = provisioningRepository;
    }

    @Transactional
    public RetailSeedRun markStatusAndAudit(
            RetailSeedRun run, String status, String errorCode, String actorSubject,
            String action, String result, String correlationId, String auditState) {
        store.setStatus(run.runId(), status, errorCode);
        RetailSeedRun updated = store.find(run.runId()).orElseThrow();
        insertAudit(updated, actorSubject, action, result, correlationId, auditState);
        return updated;
    }

    @Transactional
    public void record(
            RetailSeedRun run, String actorSubject, String action,
            String result, String correlationId, String auditState) {
        insertAudit(run, actorSubject, action, result, correlationId, auditState);
    }

    private void insertAudit(
            RetailSeedRun run, String actorSubject, String action,
            String result, String correlationId, String auditState) {
        String after = "{\"runId\":\"" + run.runId() + "\",\"status\":\"" + auditState + "\"}";
        provisioningRepository.insertAudit(
                actorSubject, null, run.identityUserId(), action, null, after,
                run.reason(), run.ticketReference(), result, correlationId);
    }
}
