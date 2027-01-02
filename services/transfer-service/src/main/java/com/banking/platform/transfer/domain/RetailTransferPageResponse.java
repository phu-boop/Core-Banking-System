package com.banking.platform.transfer.domain;

import java.util.List;

public record RetailTransferPageResponse(
        List<RetailTransferRecord> items,
        int page,
        int size,
        long total) {
}
