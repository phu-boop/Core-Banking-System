package com.banking.platform.error.contract;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * 401 entry point: RFC 9110 §15.5.3 requires WWW-Authenticate; RFC 6750 §3 defines the
 * Bearer error codes. Returns an RFC 9457 body with correlation/trace IDs instead of an
 * empty response.
 */
public class ProblemAuthenticationEntryPoint implements AuthenticationEntryPoint {
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        var problem = BankingProblems.of(
                HttpStatus.UNAUTHORIZED, ErrorCodes.INVALID_TOKEN,
                "Unauthorized", "A valid bearer access token is required.",
                request.getRequestURI());
        response.setHeader("WWW-Authenticate",
                "Bearer realm=\"core-banking\", error=\"invalid_token\"");
        ProblemJson.write(response, HttpStatus.UNAUTHORIZED.value(), problem);
    }
}
