package com.banking.platform.error.contract;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Installs the RFC 9457 error contract, correlation filter, fallback advice and (when Spring
 * Security is present) problem-aware 401/403 handlers into every service.
 *
 * <p>No business exceptions are defined here: each bounded context keeps its own domain
 * exceptions and local advice.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class ErrorContractAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    CorrelationIdFilter correlationIdFilter(Environment environment) {
        return new CorrelationIdFilter(
                environment.getProperty("spring.application.name", "core-banking"));
    }

    @Bean
    @ConditionalOnMissingBean
    BankingProblemAdvice bankingProblemAdvice() {
        return new BankingProblemAdvice();
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(SecurityFilterChain.class)
    static class SecurityProblemConfiguration {
        @Bean
        @ConditionalOnMissingBean
        ProblemAuthenticationEntryPoint problemAuthenticationEntryPoint() {
            return new ProblemAuthenticationEntryPoint();
        }

        @Bean
        @ConditionalOnMissingBean
        ProblemAccessDeniedHandler problemAccessDeniedHandler() {
            return new ProblemAccessDeniedHandler();
        }

        @Bean
        @ConditionalOnMissingBean
        BankingSecurityProblemAdvice bankingSecurityProblemAdvice() {
            return new BankingSecurityProblemAdvice();
        }

        @Bean
        @ConditionalOnMissingBean
        @ConditionalOnClass(BearerTokenAuthenticationFilter.class)
        ProblemBearerTokenAuthenticationPostProcessor problemBearerTokenAuthenticationPostProcessor() {
            return new ProblemBearerTokenAuthenticationPostProcessor();
        }
    }
}
