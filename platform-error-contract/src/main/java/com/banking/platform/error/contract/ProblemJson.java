package com.banking.platform.error.contract;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;

/** Writes ProblemDetail with flattened RFC 9457 extension members for servlet entry points. */
final class ProblemJson {
    static final ObjectMapper MAPPER = new ObjectMapper()
            .addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class);

    private ProblemJson() {}

    static void write(HttpServletResponse response, int status, ProblemDetail problem)
            throws IOException {
        response.setStatus(status);
        response.setContentType(BankingProblems.PROBLEM_JSON.toString());
        MAPPER.writeValue(response.getOutputStream(), problem);
    }
}
