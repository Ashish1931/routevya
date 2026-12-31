package com.busbooking.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for Routevya's provider-neutral payment layer.
 *
 * <p><strong>Production safety rule (Decision #7):</strong> The simulated payment
 * provider MUST remain disabled whenever the {@code prod} profile is active,
 * regardless of {@code APP_DATA_MODE}.</p>
 */
@ConfigurationProperties(prefix = "app.payment")
public record PaymentProperties(
        String provider,
        boolean sandboxEnabled,
        String webhookSecret,
        Duration webhookMaxSkew,
        Duration minCheckoutBuffer
) {
    public static final String SIMULATED_PROVIDER_CODE = "SIMULATED";
    public static final Duration DEFAULT_WEBHOOK_MAX_SKEW = Duration.ofMinutes(5);
    public static final Duration DEFAULT_MIN_CHECKOUT_BUFFER = Duration.ZERO;

    public PaymentProperties {
        provider = (provider == null || provider.isBlank()) ? "" : provider.trim();
        webhookSecret = webhookSecret == null ? "" : webhookSecret;
        webhookMaxSkew = (webhookMaxSkew == null || webhookMaxSkew.isZero() || webhookMaxSkew.isNegative())
                ? DEFAULT_WEBHOOK_MAX_SKEW
                : webhookMaxSkew;
        minCheckoutBuffer = (minCheckoutBuffer == null || minCheckoutBuffer.isNegative())
                ? DEFAULT_MIN_CHECKOUT_BUFFER
                : minCheckoutBuffer;
    }
}
