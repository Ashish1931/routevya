package com.busbooking.service.payment;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Shared payment helpers for exact INR-to-paise arithmetic, SHA-256 digests,
 * and opaque stable merchant reference generation ({@code payment_ref}).
 */
public final class PaymentCryptoAndMoney {

    private static final char[] REF_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final int PAYMENT_REF_RANDOM_LENGTH = 16; // 80 bits CSPRNG
    private static final HexFormat HEX = HexFormat.of();
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private PaymentCryptoAndMoney() {}

    public static String generatePaymentRef() {
        StringBuilder sb = new StringBuilder("PAY-");
        for (int i = 0; i < PAYMENT_REF_RANDOM_LENGTH; i++) {
            sb.append(REF_ALPHABET[SECURE_RANDOM.nextInt(REF_ALPHABET.length)]);
        }
        return sb.toString();
    }

    public static long toExactPaise(BigDecimal amountInr) {
        if (amountInr == null || amountInr.signum() < 0) {
            throw new IllegalArgumentException("INR amount must be non-null and non-negative.");
        }
        return amountInr.movePointRight(2).longValueExact();
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HEX.formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable.", ex);
        }
    }

    public static String sha256Hex(String text) {
        return sha256Hex(text.getBytes(StandardCharsets.UTF_8));
    }
}
