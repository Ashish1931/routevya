package com.busbooking.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.busbooking.service.payment.SimulatedSandboxPaymentProvider;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.ObjectMapper;

class PaymentSafetyGuardTest {

    @Test
    void allowsSimulatedProviderInNonProductionProfiles() {
        MockEnvironment devEnv = new MockEnvironment().withProperty("app.data-mode", "SAMPLE");
        devEnv.setActiveProfiles("dev");
        PaymentProperties props = new PaymentProperties(
                "SIMULATED", true, "dev-secret", Duration.ofMinutes(5), Duration.ZERO, 65_536
        );
        new PaymentSafetyGuard(devEnv, props).afterPropertiesSet();
    }

    @Test
    void failsStartupWhenProdProfileIsActiveAndSandboxEnabledRegardlessOfDataMode() {
        for (String dataMode : new String[]{"LIVE", "SAMPLE"}) {
            MockEnvironment prodEnv = new MockEnvironment().withProperty("app.data-mode", dataMode);
            prodEnv.setActiveProfiles("prod");
            PaymentProperties props = new PaymentProperties(
                    "", true, "some-secret", Duration.ofMinutes(5), Duration.ZERO, 65_536
            );
            assertThatThrownBy(() -> new PaymentSafetyGuard(prodEnv, props).afterPropertiesSet())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("prod");
        }
    }

    @Test
    void failsStartupWhenProdProfileIsActiveAndSimulatedProviderConfiguredEvenIfSandboxFlagFalse() {
        MockEnvironment prodEnv = new MockEnvironment().withProperty("app.data-mode", "SAMPLE");
        prodEnv.setActiveProfiles("prod");
        PaymentProperties props = new PaymentProperties(
                "SIMULATED", false, "", Duration.ofMinutes(5), Duration.ZERO, 65_536
        );
        assertThatThrownBy(() -> new PaymentSafetyGuard(prodEnv, props).afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("prod");
    }

    @Test
    void allowsProdProfileWhenSimulatedProviderIsDisabledAndUnset() {
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        PaymentProperties props = new PaymentProperties(
                "", false, "", Duration.ofMinutes(5), Duration.ZERO, 65_536
        );
        new PaymentSafetyGuard(prodEnv, props).afterPropertiesSet();
    }

    @Test
    void failsStartupWhenSandboxEnabledWithoutWebhookSecret() {
        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles("dev");
        PaymentProperties props = new PaymentProperties(
                "SIMULATED", true, "   ", Duration.ofMinutes(5), Duration.ZERO, 65_536
        );
        assertThatThrownBy(() -> new PaymentSafetyGuard(devEnv, props).afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("webhook-secret");
    }

    @Test
    void simulatedProviderBeanIsNeverRegisteredUnderProdProfile() {
        new ApplicationContextRunner()
                .withBean(PaymentProperties.class, () -> new PaymentProperties(
                        "SIMULATED", true, "test-secret", Duration.ofMinutes(5), Duration.ZERO, 65_536
                ))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(Clock.class, () -> Clock.systemUTC())
                .withBean(SimulatedSandboxPaymentProvider.class)
                .withPropertyValues("spring.profiles.active=prod", "app.payment.sandbox-enabled=true")
                .run(context -> assertThat(context).doesNotHaveBean(SimulatedSandboxPaymentProvider.class));
    }
}
