package com.busbooking.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.busbooking.BusBookingApplication;
import com.busbooking.controller.BookingController;
import com.busbooking.service.BookingTokenService;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.rate-limit.enabled=true",
        "app.rate-limit.trusted-proxies=10.0.0.1",
        "app.rate-limit.draft-creation.max-requests=2",
        "app.rate-limit.draft-creation.window=PT1M",
        "app.rate-limit.draft-retrieval.max-requests=3",
        "app.rate-limit.draft-retrieval.window=PT1M"
})
class BookingRateLimitApiIntegrationTest {

    static {
        BusBookingApplication.ensureUtcDefaultTimezone();
    }

    private static final Instant FIXED_NOW_UTC = Instant.parse("2027-01-05T19:00:00Z");

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedRateLimitClock() {
            return Clock.fixed(FIXED_NOW_UTC, ZoneOffset.UTC);
        }
    }

    @Autowired private WebApplicationContext context;
    @Autowired private BookingTokenService tokenService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void enforcesIndependentPerIpLimitsPreservesNoStoreAndGeneric404AndRejectsSpoofing() throws Exception {
        String unknownToken = tokenService.generateAccessToken();
        String malformedToken = "not-a-valid-token";

        // 1. Untrusted peer spoofing X-Forwarded-For is tracked by its actual remoteAddr (198.51.100.1).
        for (int i = 0; i < 3; i++) {
            String fakeForwardedIp = "203.0.113." + (10 + i);
            mockMvc.perform(get("/api/v1/bookings/current")
                            .with(req -> { req.setRemoteAddr("198.51.100.1"); return req; })
                            .header("X-Forwarded-For", fakeForwardedIp)
                            .header(BookingController.BOOKING_TOKEN_HEADER, i == 0 ? malformedToken : unknownToken))
                    .andExpect(status().isNotFound())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                    .andExpect(jsonPath("$.code", is("BOOKING_NOT_FOUND")))
                    .andExpect(jsonPath("$.message", is("Booking not found.")));
        }

        // 4th retrieval from same untrusted peer (even with a new spoofed XFF) -> 429 + Retry-After + no-store
        MvcResult limitedRetrieval = mockMvc.perform(get("/api/v1/bookings/current")
                        .with(req -> { req.setRemoteAddr("198.51.100.1"); return req; })
                        .header("X-Forwarded-For", "203.0.113.99")
                        .header(BookingController.BOOKING_TOKEN_HEADER, unknownToken))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.status", is(429)))
                .andExpect(jsonPath("$.code", is("RATE_LIMIT_EXCEEDED")))
                .andExpect(jsonPath("$.message", is("Too many requests. Please try again later.")))
                .andReturn();

        assertThat(Long.parseLong(limitedRetrieval.getResponse().getHeader(HttpHeaders.RETRY_AFTER)))
                .isBetween(1L, 60L);
        assertThat(limitedRetrieval.getResponse().getContentAsString())
                .doesNotContain(unknownToken, malformedToken);

        // 2. Draft-creation bucket for the SAME IP (198.51.100.1) is completely independent.
        String invalidBody = "{}";
        mockMvc.perform(post("/api/v1/bookings/drafts")
                        .with(req -> { req.setRemoteAddr("198.51.100.1"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/bookings/drafts")
                        .with(req -> { req.setRemoteAddr("198.51.100.1"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/bookings/drafts")
                        .with(req -> { req.setRemoteAddr("198.51.100.1"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.code", is("RATE_LIMIT_EXCEEDED")));

        // 3. Trusted proxy forwards distinct IPv6 client cleanly -> NOT blocked by 198.51.100.1's limit.
        mockMvc.perform(get("/api/v1/bookings/current")
                        .with(req -> { req.setRemoteAddr("10.0.0.1"); return req; })
                        .header("X-Forwarded-For", "2001:db8::42")
                        .header(BookingController.BOOKING_TOKEN_HEADER, unknownToken))
                .andExpect(status().isNotFound())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.code", is("BOOKING_NOT_FOUND")));
    }
}
