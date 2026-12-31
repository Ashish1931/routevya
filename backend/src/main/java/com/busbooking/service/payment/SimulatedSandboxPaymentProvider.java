package com.busbooking.service.payment;

import com.busbooking.config.PaymentProperties;
import com.busbooking.exception.UnauthorizedException;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Simulated payment provider strictly for non-production development, test, and
 * hackathon demo profiles.
 *
 * <p><strong>SIMULATED PAYMENT — NO REAL MONEY IS TRANSFERRED.</strong>
 * Enforces real HMAC-SHA256 signature verification and timestamp replay checks
 * against exact raw webhook bytes so the demo exercises the exact same security
 * and confirmation boundaries expected of a future live provider.</p>
 */
@Component
@Profile("!prod")
@ConditionalOnProperty(prefix = "app.payment", name = "sandbox-enabled", havingValue = "true")
public class SimulatedSandboxPaymentProvider implements PaymentProviderAdapter {

    public static final String SIMULATED_NOTICE = "SIMULATED PAYMENT — NO REAL MONEY IS TRANSFERRED.";
    public static final String SIGNATURE_HEADER = "X-Payment-Signature";
    public static final String TIMESTAMP_HEADER = "X-Payment-Timestamp";
    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final HexFormat HEX = HexFormat.of();

    private final PaymentProperties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final ConcurrentHashMap<String, SimulatedOrder> ordersByRef = new ConcurrentHashMap<>();

    public SimulatedSandboxPaymentProvider(
            PaymentProperties properties,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        if (properties.webhookSecret().isBlank()) {
            throw new IllegalStateException("app.payment.webhook-secret must not be blank for simulated provider.");
        }
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    public String providerCode() {
        return PaymentProperties.SIMULATED_PROVIDER_CODE;
    }

    @Override
    public boolean isSimulated() {
        return true;
    }

    @Override
    public ProviderOrderResult createPaymentOrder(PaymentOrderCommand command) {
        SimulatedOrder order = ordersByRef.computeIfAbsent(command.paymentRef(), ref -> {
            String orderId = "SIM_ORD_" + ref;
            String sessionToken = "SIM_SES_" + UUID.randomUUID().toString().replace("-", "");
            return new SimulatedOrder(
                    ref,
                    orderId,
                    sessionToken,
                    command.amountPaise(),
                    command.currency(),
                    ProviderEventType.PENDING,
                    null,
                    clock.instant()
            );
        });
        return new ProviderOrderResult(order.providerOrderId(), order.sessionToken(), SIMULATED_NOTICE);
    }

    @Override
    public Optional<ProviderOrderResult> findPaymentOrderByRef(String paymentRef) {
        if (paymentRef == null || paymentRef.isBlank()) {
            return Optional.empty();
        }
        SimulatedOrder order = ordersByRef.get(paymentRef);
        if (order == null) {
            return Optional.empty();
        }
        return Optional.of(new ProviderOrderResult(order.providerOrderId(), order.sessionToken(), SIMULATED_NOTICE));
    }

    @Override
    public ProviderPaymentSnapshot fetchPaymentStatus(String paymentRef, String providerOrderId) {
        SimulatedOrder order = paymentRef != null ? ordersByRef.get(paymentRef) : null;
        if (order == null && providerOrderId != null) {
            order = ordersByRef.values().stream()
                    .filter(o -> providerOrderId.equals(o.providerOrderId()))
                    .findFirst()
                    .orElse(null);
        }
        if (order == null) {
            return null;
        }
        return new ProviderPaymentSnapshot(
                order.paymentRef(),
                order.providerOrderId(),
                order.providerPaymentId(),
                order.amountPaise(),
                order.currency(),
                order.status(),
                order.updatedAtUtc()
        );
    }

    @Override
    public VerifiedWebhookEvent verifyAndParseWebhook(byte[] rawBody, Map<String, String> headers) {
        if (rawBody == null || rawBody.length == 0) {
            throw new UnauthorizedException("INVALID_WEBHOOK_SIGNATURE", "Invalid webhook signature.");
        }
        String signatureHex = getHeaderCaseInsensitive(headers, SIGNATURE_HEADER);
        String timestampRaw = getHeaderCaseInsensitive(headers, TIMESTAMP_HEADER);
        if (signatureHex == null || signatureHex.isBlank() || timestampRaw == null || timestampRaw.isBlank()) {
            throw new UnauthorizedException("INVALID_WEBHOOK_SIGNATURE", "Invalid webhook signature.");
        }

        Instant timestamp;
        try {
            timestamp = Instant.parse(timestampRaw.trim());
        } catch (RuntimeException ex) {
            throw new UnauthorizedException("INVALID_WEBHOOK_SIGNATURE", "Invalid webhook signature.");
        }

        Duration skew = Duration.between(timestamp, clock.instant()).abs();
        if (skew.compareTo(properties.webhookMaxSkew()) > 0) {
            throw new UnauthorizedException("WEBHOOK_TIMESTAMP_OUT_OF_RANGE", "Webhook timestamp outside replay window.");
        }

        String expectedSignature = computeSignatureHex(properties.webhookSecret(), timestampRaw.trim(), rawBody);
        boolean valid = MessageDigest.isEqual(
                expectedSignature.getBytes(StandardCharsets.UTF_8),
                signatureHex.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
        );
        if (!valid) {
            throw new UnauthorizedException("INVALID_WEBHOOK_SIGNATURE", "Invalid webhook signature.");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (JacksonException ex) {
            throw new UnauthorizedException("INVALID_WEBHOOK_PAYLOAD", "Invalid webhook payload.");
        }

        String eventId = textOrNull(root, "eventId");
        String eventTypeRaw = textOrNull(root, "eventType");
        String currency = textOrNull(root, "currency");
        long amountPaise = root.has("amountPaise") && root.get("amountPaise").isIntegralNumber()
                ? root.get("amountPaise").asLong()
                : -1L;

        if (eventId == null || eventTypeRaw == null || currency == null || amountPaise < 0L) {
            throw new UnauthorizedException("INVALID_WEBHOOK_PAYLOAD", "Invalid webhook payload.");
        }

        ProviderEventType eventType;
        try {
            eventType = ProviderEventType.valueOf(eventTypeRaw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new UnauthorizedException("INVALID_WEBHOOK_PAYLOAD", "Invalid webhook payload.");
        }

        String paymentRef = textOrNull(root, "paymentRef");
        String providerOrderId = textOrNull(root, "providerOrderId");
        String providerPaymentId = textOrNull(root, "providerPaymentId");
        Instant occurredAtUtc = clock.instant();
        String occurredAtRaw = textOrNull(root, "occurredAtUtc");
        if (occurredAtRaw != null) {
            try {
                occurredAtUtc = Instant.parse(occurredAtRaw);
            } catch (RuntimeException ignored) {
                occurredAtUtc = clock.instant();
            }
        }

        return new VerifiedWebhookEvent(
                providerCode(),
                eventId,
                eventType,
                paymentRef,
                providerOrderId,
                providerPaymentId,
                amountPaise,
                currency.toUpperCase(Locale.ROOT),
                occurredAtUtc
        );
    }

    public static String computeSignatureHex(String secret, String timestampIso, byte[] rawBody) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256));
            mac.update(timestampIso.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) '.');
            byte[] digest = mac.doFinal(rawBody);
            return HEX.formatHex(digest);
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException("HMAC-SHA256 unavailable.", ex);
        }
    }

    private static String getHeaderCaseInsensitive(Map<String, String> headers, String name) {
        if (headers == null) {
            return null;
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || !value.isString()) {
            return null;
        }
        String trimmed = value.asString().trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private record SimulatedOrder(
            String paymentRef,
            String providerOrderId,
            String sessionToken,
            long amountPaise,
            String currency,
            ProviderEventType status,
            String providerPaymentId,
            Instant updatedAtUtc
    ) {}
}
