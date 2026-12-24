package com.banking.platform.error.contract;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Single correlation-id filter for every service: validates the incoming header, generates a
 * UUID when absent, publishes it to the request attribute, MDC and response header, and keeps
 * it available in error bodies. Runs before Spring Security so 401/403 carry the same ID.
 */
public class CorrelationIdFilter extends OncePerRequestFilter implements Ordered {
    private static final Logger LOGGER = LoggerFactory.getLogger(CorrelationIdFilter.class);
    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9._-]{1,64}");
    private final String serviceName;

    public CorrelationIdFilter(String serviceName) {
        this.serviceName = serviceName;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String incoming = request.getHeader(CorrelationContext.HEADER);
        if (incoming != null && !VALID.matcher(incoming).matches()) {
            var problem = BankingProblems.of(
                    HttpStatus.BAD_REQUEST, ErrorCodes.INVALID_CORRELATION_ID,
                    "Invalid correlation id",
                    "X-Correlation-Id must match [A-Za-z0-9._-]{1,64}",
                    request.getRequestURI());
            ProblemJson.write(response, HttpStatus.BAD_REQUEST.value(), problem);
            return;
        }
        String correlationId = incoming == null || incoming.isBlank()
                ? UUID.randomUUID().toString() : incoming;
        String previousCorrelationId = MDC.get(CorrelationContext.MDC_KEY);
        String previousServiceName = MDC.get("serviceName");
        long started = System.currentTimeMillis();
        request.setAttribute(CorrelationContext.REQUEST_ATTRIBUTE, correlationId);
        MDC.put(CorrelationContext.MDC_KEY, correlationId);
        MDC.put("serviceName", serviceName);
        MDC.put("httpMethod", request.getMethod());
        MDC.put("httpPath", request.getRequestURI());
        response.setHeader(CorrelationContext.HEADER, correlationId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.put("httpStatus", String.valueOf(response.getStatus()));
            MDC.put("durationMs", String.valueOf(System.currentTimeMillis() - started));
            LOGGER.info("HTTP request completed");
            restoreMdc("httpStatus", null);
            restoreMdc("durationMs", null);
            restoreMdc("httpPath", null);
            restoreMdc("httpMethod", null);
            restoreMdc(CorrelationContext.MDC_KEY, previousCorrelationId);
            restoreMdc("serviceName", previousServiceName);
        }
    }

    private static void restoreMdc(String key, String previous) {
        if (previous == null) {
            MDC.remove(key);
        } else {
            MDC.put(key, previous);
        }
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 5;
    }
}
