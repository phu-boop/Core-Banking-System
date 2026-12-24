package com.banking.platform.error.contract;

import java.util.UUID;
import org.slf4j.MDC;

/** Request-scoped correlation identifier shared by filter, MDC, logs and error bodies. */
public final class CorrelationContext {
    public static final String HEADER = "X-Correlation-Id";
    public static final String REQUEST_ATTRIBUTE = CorrelationContext.class.getName() + ".correlationId";
    public static final String MDC_KEY = "correlationId";

    private CorrelationContext() {}

    public static String currentOrGenerated() {
        String current = MDC.get(MDC_KEY);
        return current != null && !current.isBlank() ? current : UUID.randomUUID().toString();
    }
}
