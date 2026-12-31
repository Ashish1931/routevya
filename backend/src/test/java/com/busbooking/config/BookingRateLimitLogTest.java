package com.busbooking.config;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.busbooking.config.RateLimitProperties.EndpointLimit;
import com.busbooking.controller.BookingController;
import com.busbooking.service.ClientIpResolver;
import com.busbooking.service.InMemoryRateLimiter;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

class BookingRateLimitLogTest {

    @Test
    void suppressesRepeatedRejectionWarningsAndEmitsPeriodicSummaryWithoutSensitiveData() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-10T10:00:00Z"));
        RateLimitProperties props = new RateLimitProperties(
                true,
                100,
                List.of(),
                new EndpointLimit(1, Duration.ofMinutes(1)),
                new EndpointLimit(1, Duration.ofMinutes(1)),
                new EndpointLimit(2, Duration.ofMinutes(1))
        );
        BookingRateLimitInterceptor interceptor = new BookingRateLimitInterceptor(
                props,
                new ClientIpResolver(props),
                new InMemoryRateLimiter(props, clock),
                new ObjectMapper(),
                clock
        );

        String secretToken = "secret-token-should-never-appear-0123456789";
        Logger logger = (Logger) LoggerFactory.getLogger(BookingRateLimitInterceptor.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        try {
            // Exhaust retrieval bucket
            assertThat(sendGet(interceptor, "198.51.100.77", secretToken).getStatus()).isEqualTo(200);

            // 10 consecutive rejected retrieval requests within the same summary minute
            for (int i = 0; i < 10; i++) {
                MockHttpServletResponse resp = sendGet(interceptor, "198.51.100.77", secretToken);
                assertThat(resp.getStatus()).isEqualTo(429);
                assertThat(resp.getHeader(HttpHeaders.RETRY_AFTER)).isNotBlank();
                assertThat(resp.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
            }
            // Only ONE warning log emitted across 10 rejections
            assertThat(appender.list).hasSize(1);
            assertThat(appender.list.get(0).getFormattedMessage())
                    .contains("DRAFT_RETRIEVAL")
                    .doesNotContain("198.51.100.77", secretToken, "X-Booking-Token");

            // Draft-creation bucket has its own independent summary log window
            assertThat(sendPost(interceptor, "198.51.100.77").getStatus()).isEqualTo(200);
            for (int i = 0; i < 3; i++) {
                MockHttpServletResponse resp = sendPost(interceptor, "198.51.100.77");
                assertThat(resp.getStatus()).isEqualTo(429);
                assertThat(resp.getHeader(HttpHeaders.RETRY_AFTER)).isNotBlank();
            }
            assertThat(appender.list).hasSize(2);
            assertThat(appender.list.get(1).getFormattedMessage()).contains("DRAFT_CREATION");

            // Advance past 1-minute summary interval: next rejection emits summary with suppressed count = 9
            clock.advance(Duration.ofMinutes(1).plusSeconds(1));
            MockHttpServletResponse afterInterval = sendGet(interceptor, "198.51.100.77", secretToken);
            assertThat(afterInterval.getStatus()).isEqualTo(200); // request window refilled too
            MockHttpServletResponse nextRejected = sendGet(interceptor, "198.51.100.77", secretToken);
            assertThat(nextRejected.getStatus()).isEqualTo(429);
            assertThat(nextRejected.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");

            assertThat(appender.list).hasSize(3);
            assertThat(appender.list.get(2).getFormattedMessage())
                    .contains("DRAFT_RETRIEVAL")
                    .contains("suppressedSinceLastLog=9")
                    .doesNotContain("198.51.100.77", secretToken);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    private static MockHttpServletResponse sendGet(
            BookingRateLimitInterceptor interceptor,
            String remoteAddr,
            String token
    ) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/bookings/current");
        req.setServletPath("/api/v1/bookings/current");
        req.setRemoteAddr(remoteAddr);
        req.addHeader(BookingController.BOOKING_TOKEN_HEADER, token);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        interceptor.preHandle(req, resp, new Object());
        return resp;
    }

    private static MockHttpServletResponse sendPost(
            BookingRateLimitInterceptor interceptor,
            String remoteAddr
    ) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/bookings/drafts");
        req.setServletPath("/api/v1/bookings/drafts");
        req.setRemoteAddr(remoteAddr);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        interceptor.preHandle(req, resp, new Object());
        return resp;
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;
        private final ZoneId zone;

        private MutableClock(Instant initial) {
            this(initial, ZoneOffset.UTC);
        }

        private MutableClock(Instant initial, ZoneId zone) {
            this.current = new AtomicReference<>(initial);
            this.zone = zone;
        }

        void advance(Duration duration) {
            current.updateAndGet(now -> now.plus(duration));
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(current.get(), zone);
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }
}
