package com.banking.platform.payment.integration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class MockInterbankProviderAdapterTests {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(MockInterbankProviderAdapter.class);

    @Test
    void mockAdapterIsDisabledWhenPropertyIsUnsetOrFalse() {
        runner.run(context ->
                assertThat(context).doesNotHaveBean(MockInterbankProviderAdapter.class));

        runner.withPropertyValues("payment.provider.mock.enabled=false")
                .run(context ->
                        assertThat(context).doesNotHaveBean(MockInterbankProviderAdapter.class));
    }

    @Test
    void mockAdapterIsDisabledUnderProductionProfileEvenWhenPropertyIsTrue() {
        runner.withPropertyValues(
                        "spring.profiles.active=production",
                        "payment.provider.mock.enabled=true")
                .run(context ->
                        assertThat(context).doesNotHaveBean(MockInterbankProviderAdapter.class));
    }

    @Test
    void mockAdapterLoadsOnlyWhenExplicitlyEnabledOutsideProduction() {
        runner.withPropertyValues(
                        "spring.profiles.active=local",
                        "payment.provider.mock.enabled=true")
                .run(context ->
                        assertThat(context).hasSingleBean(MockInterbankProviderAdapter.class));
    }
}
