package com.banking.platform.corporate.web;

import com.banking.platform.error.contract.CorrelationContext;

/** Compatibility constants; the filter itself comes from platform-error-contract. */
public final class CorrelationIdFilter {
    public static final String CORRELATION_ID_ATTRIBUTE = CorrelationContext.REQUEST_ATTRIBUTE;

    private CorrelationIdFilter() {}
}
