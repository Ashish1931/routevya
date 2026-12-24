package com.busbooking.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Generates high-entropy opaque booking access tokens (256-bit CSPRNG),
 * SHA-256 hex digests for hash-at-rest storage, and short human-readable
 * display codes (support label only, never an access credential).
 */
@Service
public class BookingTokenService {

    private static final int TOKEN_BYTE_LENGTH = 32; // 256 bits
    private static final int DISPLAY_CODE_RANDOM_LENGTH = 6;
    private static final Pattern ACCESS_TOKEN_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{43}$");
    // Crockford Base32 alphabet (excludes I, L, O, U for readability).
    private static final char[] DISPLAY_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final Base64.Encoder BASE64_URL_NO_PAD = Base64.getUrlEncoder().withoutPadding();
    private static final HexFormat HEX = HexFormat.of();

    private final SecureRandom secureRandom = new SecureRandom();

    public String generateAccessToken() {
        byte[] bytes = new byte[TOKEN_BYTE_LENGTH];
        secureRandom.nextBytes(bytes);
        return BASE64_URL_NO_PAD.encodeToString(bytes);
    }

    public String sha256Hex(String plaintextToken) {
        if (plaintextToken == null || plaintextToken.isBlank()) {
            throw new IllegalArgumentException("Token must not be null or blank.");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(plaintextToken.getBytes(StandardCharsets.UTF_8));
            return HEX.formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable.", ex);
        }
    }

    public String generateDisplayCode() {
        StringBuilder sb = new StringBuilder("RV-D-");
        for (int i = 0; i < DISPLAY_CODE_RANDOM_LENGTH; i++) {
            sb.append(DISPLAY_ALPHABET[secureRandom.nextInt(DISPLAY_ALPHABET.length)]);
        }
        return sb.toString();
    }

    public boolean isValidAccessTokenFormat(String token) {
        return token != null && ACCESS_TOKEN_PATTERN.matcher(token).matches();
    }

    public boolean hashesEqual(String expectedHashHex, String actualHashHex) {
        if (expectedHashHex == null || actualHashHex == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expectedHashHex.getBytes(StandardCharsets.UTF_8),
                actualHashHex.getBytes(StandardCharsets.UTF_8)
        );
    }
}
