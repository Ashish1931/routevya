package com.busbooking.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PiiMaskerTest {

    @Test
    void masksEmailsSafely() {
        assertThat(PiiMasker.maskEmail("asha.kulkarni@example.com")).isEqualTo("a***@example.com");
        assertThat(PiiMasker.maskEmail("a@example.com")).isEqualTo("a***@example.com");
        assertThat(PiiMasker.maskEmail("  rohan@domain.in  ")).isEqualTo("r***@domain.in");
        assertThat(PiiMasker.maskEmail("invalid-email")).isEqualTo("***");
        assertThat(PiiMasker.maskEmail("@example.com")).isEqualTo("***");
        assertThat(PiiMasker.maskEmail(null)).isEqualTo("***");
    }

    @Test
    void masksPhonesSafely() {
        assertThat(PiiMasker.maskPhone("+919876543210")).isEqualTo("******3210");
        assertThat(PiiMasker.maskPhone("+91 98765-43210")).isEqualTo("******3210");
        assertThat(PiiMasker.maskPhone("123")).isEqualTo("******");
        assertThat(PiiMasker.maskPhone("")).isEqualTo("******");
        assertThat(PiiMasker.maskPhone(null)).isEqualTo("******");
    }
}
