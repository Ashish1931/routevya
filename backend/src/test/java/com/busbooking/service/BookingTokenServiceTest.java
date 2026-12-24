package com.busbooking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BookingTokenServiceTest {

    private final BookingTokenService service = new BookingTokenService();

    @Test
    void generatesHighEntropyUrlSafeUniqueTokensAndSha256HexDigests() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            String token = service.generateAccessToken();
            assertThat(token).hasSize(43).matches("^[A-Za-z0-9_-]{43}$");
            tokens.add(token);

            String hash1 = service.sha256Hex(token);
            String hash2 = service.sha256Hex(token);
            assertThat(hash1).hasSize(64).matches("^[0-9a-f]{64}$");
            assertThat(hash1).isEqualTo(hash2).isNotEqualTo(token);
        }
        assertThat(tokens).hasSize(100);
    }

    @Test
    void generatesReadableCrockfordDisplayCodesAndRejectsBlankTokensForHashing() {
        for (int i = 0; i < 50; i++) {
            assertThat(service.generateDisplayCode()).matches("^RV-D-[0-9A-HJ-NP-Z]{6}$");
        }
        assertThatThrownBy(() -> service.sha256Hex(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.sha256Hex("   ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void validatesAccessTokenFormatAndComparesHashesSafely() {
        String valid = service.generateAccessToken();
        assertThat(service.isValidAccessTokenFormat(valid)).isTrue();
        assertThat(service.isValidAccessTokenFormat(null)).isFalse();
        assertThat(service.isValidAccessTokenFormat("")).isFalse();
        assertThat(service.isValidAccessTokenFormat("short-token")).isFalse();
        assertThat(service.isValidAccessTokenFormat(valid + "a")).isFalse();
        assertThat(service.isValidAccessTokenFormat(valid.substring(0, 42) + "=")).isFalse();

        String hash = service.sha256Hex(valid);
        assertThat(service.hashesEqual(hash, service.sha256Hex(valid))).isTrue();
        assertThat(service.hashesEqual(hash, "0".repeat(64))).isFalse();
        assertThat(service.hashesEqual(null, hash)).isFalse();
        assertThat(service.hashesEqual(hash, null)).isFalse();
    }
}
