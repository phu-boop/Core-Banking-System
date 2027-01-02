package com.banking.platform.transfer.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        name = "transfer.scheduled.enabled",
        havingValue = "true",
        matchIfMissing = true)
public class ScheduledTransferRunner {
    private static final Logger LOGGER = LoggerFactory.getLogger(ScheduledTransferRunner.class);

    private final ScheduledTransferExecutionService executionService;

    public ScheduledTransferRunner(ScheduledTransferExecutionService executionService) {
        this.executionService = executionService;
    }

    @Scheduled(fixedDelayString = "${transfer.scheduled.poll-delay-ms:60000}")
    public void runDueScheduledTransfers() {
        int processed = executionService.processDueTransfers();
        if (processed > 0) {
            LOGGER.info("Scheduled transfer runner processed {} due transfer(s)", processed);
        }
    }
}
