package com.busbooking.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * Fails application startup safely if the simulated payment provider is enabled
 * under the {@code prod} profile — regardless of {@code APP_DATA_MODE}.
 *
 * <p>Enforces Product Decision #7 as a hard startup invariant alongside profile
 * conditions on {@code SimulatedSandboxPaymentProvider}.</p>
 */
@Component
public class PaymentSafetyGuard implements InitializingBean {

    private final Environment environment;
    private final PaymentProperties properties;

    public PaymentSafetyGuard(Environment environment, PaymentProperties properties) {
        this.environment = environment;
        this.properties = properties;
    }

    @Override
    public void afterPropertiesSet() {
        boolean prodActive = environment.acceptsProfiles(Profiles.of("prod"));
        boolean simulatedConfigured = PaymentProperties.SIMULATED_PROVIDER_CODE.equalsIgnoreCase(properties.provider());

        if (prodActive && (properties.sandboxEnabled() || simulatedConfigured)) {
            throw new IllegalStateException(
                    "Simulated payment provider MUST be disabled when the 'prod' profile is active "
                            + "(regardless of APP_DATA_MODE)."
            );
        }

        if (properties.sandboxEnabled() && properties.webhookSecret().isBlank()) {
            throw new IllegalStateException(
                    "app.payment.webhook-secret must be configured when app.payment.sandbox-enabled=true."
            );
        }
    }
}
