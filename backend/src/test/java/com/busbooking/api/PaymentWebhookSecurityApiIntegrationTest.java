package com.busbooking.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.busbooking.BusBookingApplication;
import com.busbooking.config.PaymentProperties;
import com.busbooking.controller.BookingController;
import com.busbooking.controller.PaymentController;
import com.busbooking.controller.PaymentWebhookController;
import com.busbooking.repository.PaymentEventRepository;
import com.busbooking.service.payment.SimulatedSandboxPaymentProvider;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.rate-limit.enabled=true",
        "app.rate-limit.draft-creation.max-requests=2",
        "app.rate-limit.draft-creation.window=PT1M",
        "app.rate-limit.draft-retrieval.max-requests=2",
        "app.rate-limit.draft-retrieval.window=PT1M",
        "app.rate-limit.payment-webhook.max-requests=2",
        "app.rate-limit.payment-webhook.window=PT1M",
        "app.payment.max-webhook-body-bytes=128"
})
class PaymentWebhookSecurityApiIntegrationTest {

    static {
        BusBookingApplication.ensureUtcDefaultTimezone();
    }

    private static final Instant FIXED_NOW_UTC = Instant.parse("2027-01-12T10:00:00Z");

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedWebhookSecurityClock() {
            return Clock.fixed(FIXED_NOW_UTC, ZoneOffset.UTC);
        }
    }

    @Autowired private WebApplicationContext context;
    @Autowired private PaymentProperties paymentProperties;
    @Autowired private PaymentEventRepository eventRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        eventRepository.deleteAll();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void rejectsOversizedWebhookBeforeSignatureCheckAndNeverPersists() throws Exception {
        byte[] oversized = ("{\"pad\":\"" + "x".repeat(200) + "\"}").getBytes(StandardCharsets.UTF_8);
        assertThat(oversized.length).isGreaterThan(paymentProperties.maxWebhookBodyBytes());

        // Even with a valid timestamp and intentionally invalid signature, size check rejects with 413 FIRST.
        mockMvc.perform(post("/api/v1/payments/webhooks/SIMULATED")
                        .with(req -> { req.setRemoteAddr("198.51.100.10"); return req; })
                        .header(SimulatedSandboxPaymentProvider.SIGNATURE_HEADER, "invalid-sig")
                        .header(SimulatedSandboxPaymentProvider.TIMESTAMP_HEADER, FIXED_NOW_UTC.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(oversized))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code", is(PaymentWebhookController.PAYLOAD_TOO_LARGE_CODE)));

        // Second request with oversized body lacking explicit Content-Length (-1) is still bounded & rejected with 413.
        mockMvc.perform(post("/api/v1/payments/webhooks/SIMULATED")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.10");
                            req.setContent(oversized);
                            req.removeHeader(HttpHeaders.CONTENT_LENGTH);
                            return req;
                        })
                        .header(SimulatedSandboxPaymentProvider.SIGNATURE_HEADER, "invalid-sig")
                        .header(SimulatedSandboxPaymentProvider.TIMESTAMP_HEADER, FIXED_NOW_UTC.toString())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code", is(PaymentWebhookController.PAYLOAD_TOO_LARGE_CODE)));

        // 3rd request from same IP hits dedicated PAYMENT_WEBHOOK rate limit (max=2) -> 429 + Retry-After.
        byte[] small = "{}".getBytes(StandardCharsets.UTF_8);
        mockMvc.perform(post("/api/v1/payments/webhooks/SIMULATED")
                        .with(req -> { req.setRemoteAddr("198.51.100.10"); return req; })
                        .header(SimulatedSandboxPaymentProvider.SIGNATURE_HEADER, "invalid-sig")
                        .header(SimulatedSandboxPaymentProvider.TIMESTAMP_HEADER, FIXED_NOW_UTC.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(small))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.code", is("RATE_LIMIT_EXCEEDED")));

        // Independent PAYMENT_INITIATION and PAYMENT_STATUS buckets for the SAME IP are completely unaffected!
        mockMvc.perform(post("/api/v1/bookings/current/payments")
                        .with(req -> { req.setRemoteAddr("198.51.100.10"); return req; })
                        .header(BookingController.BOOKING_TOKEN_HEADER, "bad-token")
                        .header(PaymentController.IDEMPOTENCY_KEY_HEADER, "k-indep"))
                .andExpect(status().isNotFound())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        mockMvc.perform(get("/api/v1/bookings/current/payments")
                        .with(req -> { req.setRemoteAddr("198.51.100.10"); return req; })
                        .header(BookingController.BOOKING_TOKEN_HEADER, "bad-token"))
                .andExpect(status().isNotFound())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        assertThat(eventRepository.count()).isZero();
    }
}
