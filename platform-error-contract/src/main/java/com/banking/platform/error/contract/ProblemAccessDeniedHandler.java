package com.banking.platform.error.contract;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;

/** 403 handler: authorization denial as RFC 9457 with a stable machine-readable code. */
public class ProblemAccessDeniedHandler implements AccessDeniedHandler {
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        var problem = BankingProblems.of(
                HttpStatus.FORBIDDEN, ErrorCodes.ACCESS_DENIED,
                "Forbidden", "Access to this operation is denied.", request.getRequestURI());
        ProblemJson.write(response, HttpStatus.FORBIDDEN.value(), problem);
    }
}
