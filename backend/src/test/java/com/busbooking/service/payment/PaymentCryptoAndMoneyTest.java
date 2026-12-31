package com.busbooking.service.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.busbooking.config.PaymentProperties;
import com.busbooking.exception.UnauthorizedException;
import com.busbooking.service.payment.PaymentProviderAdapter.ProviderEventType;
import com.busbooking.service.payment.PaymentProviderAdapter.VerifiedWebhookEvent;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class PaymentCryptoAndMoneyTest {

    private static final Instant FIXED_NOW = Instant.parse("2027-01-10T10:00:00Z");
    private static final String SECRET = "unit-test-hmac-secret-not-for-prod";

    @Test
    void convertsInrToExactPaiseAndRejectsInvalidValues() {
        assertThat(PaymentCryptoAndMoney.toExactPaise(new BigDecimal("0.00"))).isZero();
        assertThat(PaymentCryptoAndMoney.toExactPaise(new BigDecimal("699.00"))).isEqualTo(69_900L);
        assertThat(PaymentCryptoAndMoney.toExactPaise(new BigDecimal("1234.56"))).isEqualTo(123_456L);
        assertThatThrownBy(() -> PaymentCryptoAndMoney.toExactPaise(new BigDecimal("-1.00")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PaymentCryptoAndMoney.toExactPaise(new BigDecimal("1.234")))
                .isInstanceOf(ArithmeticException.class);
    }

    @Test
    void generatesUniqueStablePaymentReferences() {
        String refA = PaymentCryptoAndMoney.generatePaymentRef();
        String refB = PaymentCryptoAndMoney.generatePaymentRef();
        assertThat(refA).matches("^PAY-[0-9A-HJKMNP-TV-Z]{16}$");
        assertThat(refB).matches("^PAY-[0-9A-HJKMNP-TV-Z]{16}$").isNotEqualTo(refA);
    }

    @Test
    void verifiesWebhookHmacAndReplayWindowAgainstExactRawBytes() {
        PaymentProperties props = new PaymentProperties(
                "SIMULATED", true, SECRET, Duration.ofMinutes(5), Duration.ZERO, 65_536
        );
        SimulatedSandboxPaymentProvider provider = new SimulatedSandboxPaymentProvider(
                props, new ObjectMapper(), Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );

        String ts = FIXED_NOW.toString();
        byte[] raw = """
                {"eventId":"evt_1","eventType":"CAPTURED","paymentRef":"PAY-0123456789ABCDEF","providerOrderId":"SIM_ORD_1","providerPaymentId":"SIM_PAY_1","amountPaise":69900,"currency":"INR"}
                """.getBytes(StandardCharsets.UTF_8);
        String sig = SimulatedSandboxPaymentProvider.computeSignatureHex(SECRET, ts, raw);

        VerifiedWebhookEvent verified = provider.verifyAndParseWebhook(raw, Map.of(
                SimulatedSandboxPaymentProvider.SIGNATURE_HEADER, sig,
                SimulatedSandboxPaymentProvider.TIMESTAMP_HEADER, ts
        ));
        assertThat(verified.eventType()).isEqualTo(ProviderEventType.CAPTURED);
        assertThat(verified.amountPaise()).isEqualTo(69_900L);
        assertThat(verified.currency()).isEqualTo("INR");

        // Tampered raw body (even single space change) must fail HMAC verification.
        byte[] tampered = (new String(raw, StandardCharsets.UTF_8) + " ").getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> provider.verifyAndParseWebhook(tampered, Map.of(
                SimulatedSandboxPaymentProvider.SIGNATURE_HEADER, sig,
                SimulatedSandboxPaymentProvider.TIMESTAMP_HEADER, ts
        ))).isInstanceOf(UnauthorizedException.class);

        // Wrong secret fails.
        String badSig = SimulatedSandboxPaymentProvider.computeSignatureHex("wrong-secret", ts, raw);
        assertThatThrownBy(() -> provider.verifyAndParseWebhook(raw, Map.of(
                SimulatedSandboxPaymentProvider.SIGNATURE_HEADER, badSig,
                SimulatedSandboxPaymentProvider.TIMESTAMP_HEADER, ts
        ))).isInstanceOf(UnauthorizedException.class);

        // Stale timestamp outside ±5 min replay window fails.
        String staleTs = FIXED_NOW.minus(Duration.ofMinutes(6)).toString();
        String staleSig = SimulatedSandboxPaymentProvider.computeSignatureHex(SECRET, staleTs, raw);
        assertThatThrownBy(() -> provider.verifyAndParseWebhook(raw, Map.of(
                SimulatedSandboxPaymentProvider.SIGNATURE_HEADER, staleSig,
                SimulatedSandboxPaymentProvider.TIMESTAMP_HEADER, staleTs
        ))).isInstanceOf(UnauthorizedException.class);

        // Missing headers fail.
        assertThatThrownBy(() -> provider.verifyAndParseWebhook(raw, Map.of()))
                .isInstanceOf(UnauthorizedException.class);
    }
}
