package com.busbooking.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for per-client-IP in-memory rate limiting.
 *
 * <p>Limits apply per JVM process (not distributed across multiple replicas).
 * {@code trustedProxies} is empty by default so {@code X-Forwarded-For} headers
 * are ignored unless the direct socket peer matches a configured trusted proxy
 * IP or CIDR block.</p>
 */
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(
        boolean enabled,
        int maxTrackedClients,
        List<String> trustedProxies,
        EndpointLimit draftCreation,
        EndpointLimit draftRetrieval,
        EndpointLimit paymentWebhook
) {
    public static final int DEFAULT_MAX_TRACKED_CLIENTS = 10_000;
    public static final EndpointLimit DEFAULT_DRAFT_CREATION = new EndpointLimit(5, Duration.ofMinutes(1));
    public static final EndpointLimit DEFAULT_DRAFT_RETRIEVAL = new EndpointLimit(30, Duration.ofMinutes(1));
    public static final EndpointLimit DEFAULT_PAYMENT_WEBHOOK = new EndpointLimit(60, Duration.ofMinutes(1));

    public RateLimitProperties {
        if (maxTrackedClients <= 0) {
            maxTrackedClients = DEFAULT_MAX_TRACKED_CLIENTS;
        }
        trustedProxies = trustedProxies == null
                ? List.of()
                : trustedProxies.stream()
                        .filter(entry -> entry != null && !entry.isBlank())
                        .map(String::trim)
                        .toList();
        draftCreation = draftCreation == null ? DEFAULT_DRAFT_CREATION : draftCreation;
        draftRetrieval = draftRetrieval == null ? DEFAULT_DRAFT_RETRIEVAL : draftRetrieval;
        paymentWebhook = paymentWebhook == null ? DEFAULT_PAYMENT_WEBHOOK : paymentWebhook;
    }

    public record EndpointLimit(int maxRequests, Duration window) {
        public EndpointLimit {
            if (maxRequests <= 0) {
                throw new IllegalArgumentException("Rate limit maxRequests must be positive.");
            }
            if (window == null || window.isZero() || window.isNegative()) {
                throw new IllegalArgumentException("Rate limit window must be positive.");
            }
        }
    }
}
