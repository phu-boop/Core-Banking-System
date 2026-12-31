package com.banking.platform.error.contract;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;

class ProblemBearerTokenAuthenticationPostProcessorTests {
    @Test
    void oidcUnavailableIsMappedToRfc9457UnauthorizedWithoutReachingTheController() throws Exception {
        DefaultListableBeanFactory beanFactory = new DefaultListableBeanFactory();
        beanFactory.registerSingleton("problemAuthenticationEntryPoint",
                new ProblemAuthenticationEntryPoint());
        ProblemBearerTokenAuthenticationPostProcessor processor =
                new ProblemBearerTokenAuthenticationPostProcessor();
        processor.setBeanFactory(beanFactory);

        AuthenticationManager failingManager = authentication -> {
            throw new AuthenticationServiceException("OIDC JWKS endpoint unreachable");
        };
        Object processed = processor.postProcessBeforeInitialization(
                new BearerTokenAuthenticationFilter((AuthenticationManager) failingManager),
                "bearerFilter");
        assertThat(processed).isInstanceOf(BearerTokenAuthenticationFilter.class);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/reports/ACCOUNT");
        request.addHeader("Authorization", "Bearer unavailable-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        ((BearerTokenAuthenticationFilter) processed).doFilter(request, response, chain);

        assertThat(chain.getRequest()).isNull();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).startsWith("application/problem+json");
        assertThat(response.getHeader("WWW-Authenticate"))
                .isEqualTo("Bearer realm=\"core-banking\", error=\"invalid_token\"");
        assertThat(response.getContentAsString())
                .contains("\"code\":\"AUTH.INVALID_TOKEN\"")
                .doesNotContain("OIDC JWKS endpoint unreachable");
    }
}
