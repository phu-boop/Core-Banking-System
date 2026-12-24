package com.banking.platform.identity.web;

import com.banking.platform.error.contract.CorrelationContext;

/** Compatibility constants; the filter itself comes from platform-error-contract. */
public final class CorrelationIdFilter {
    public static final String HEADER_NAME = CorrelationContext.HEADER;

    private CorrelationIdFilter() {}
}
