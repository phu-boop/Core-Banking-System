package com.banking.platform.transfer.application;

import com.banking.platform.transfer.application.port.out.RetailTransferRepository;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "transfer.reconcile.enabled", havingValue = "true")
public class TransferReconcileScheduler {
    private static final Logger LOGGER = LoggerFactory.getLogger(TransferReconcileScheduler.class);
    private final RetailTransferRepository retailTransferRepository;

    public TransferReconcileScheduler(RetailTransferRepository retailTransferRepository) {
        this.retailTransferRepository = retailTransferRepository;
    }

    @Scheduled(fixedDelayString = "${transfer.reconcile.delay-ms:60000}")
    public void alertUnknownTransfers() {
        List<UUID> unknownIds = retailTransferRepository.findUnknownTransfersOlderThan(Duration.ofMinutes(5));
        for (UUID transferId : unknownIds) {
            LOGGER.warn("Transfer in UNKNOWN state requires reconciliation; transferId={}", transferId);
        }
    }
}
