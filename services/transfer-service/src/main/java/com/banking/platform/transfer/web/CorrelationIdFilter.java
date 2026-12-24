package com.banking.platform.transfer.web;

import com.banking.platform.error.contract.CorrelationContext;

/** Compatibility constants; the filter itself comes from platform-error-contract. */
public final class CorrelationIdFilter {
    public static final String ATTRIBUTE = CorrelationContext.REQUEST_ATTRIBUTE;

    private CorrelationIdFilter() {}
}
