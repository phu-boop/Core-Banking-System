package com.banking.platform.error.contract;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.authentication.AuthenticationEntryPointFailureHandler;

/**
 * Routes bearer-token authentication service failures (for example OIDC/JWKS unavailable)
 * through the RFC 9457 401 entry point instead of Spring Security's default behavior of
 * rethrowing {@code AuthenticationServiceException} as a 500. Authentication still fails
 * closed: no token validation is bypassed and no request proceeds unauthenticated.
 */
public class ProblemBearerTokenAuthenticationPostProcessor
        implements BeanPostProcessor, BeanFactoryAware {
    private BeanFactory beanFactory;

    @Override
    public void setBeanFactory(BeanFactory beanFactory) throws BeansException {
        this.beanFactory = beanFactory;
    }

    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName)
            throws BeansException {
        if (bean instanceof BearerTokenAuthenticationFilter filter) {
            AuthenticationEntryPointFailureHandler handler =
                    new AuthenticationEntryPointFailureHandler(
                            beanFactory.getBean(ProblemAuthenticationEntryPoint.class));
            handler.setRethrowAuthenticationServiceException(false);
            filter.setAuthenticationFailureHandler(handler);
        }
        return bean;
    }
}
