package com.busbooking.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.busbooking.config.RateLimitProperties;
import com.busbooking.config.RateLimitProperties.EndpointLimit;
import com.busbooking.service.InMemoryRateLimiter.Bucket;
import com.busbooking.service.InMemoryRateLimiter.RateLimitDecision;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class InMemoryRateLimiterTest {

    @Test
    void enforcesLimitReturnsRetryAfterAndRefillsAfterWindowExpires() {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-10T10:00:00Z"));
        RateLimitProperties props = new RateLimitProperties(
                true,
                100,
                List.of(),
                new EndpointLimit(2, Duration.ofSeconds(60)),
                new EndpointLimit(3, Duration.ofSeconds(60))
        );
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(props, clock);

        assertThat(limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.10").allowed()).isTrue();
        assertThat(limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.10").allowed()).isTrue();

        RateLimitDecision blocked = limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.10");
        assertThat(blocked.allowed()).isFalse();
        assertThat(blocked.retryAfterSeconds()).isEqualTo(60L);

        clock.advance(Duration.ofSeconds(25).plusMillis(200));
        RateLimitDecision stillBlocked = limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.10");
        assertThat(stillBlocked.allowed()).isFalse();
        assertThat(stillBlocked.retryAfterSeconds()).isEqualTo(35L);

        // Advance to exact window end -> fresh window opens
        clock.set(Instant.parse("2027-01-10T10:01:00Z"));
        assertThat(limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.10").allowed()).isTrue();
    }

    @Test
    void isolatesBucketsAndClientIpsIndependently() {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-10T10:00:00Z"));
        RateLimitProperties props = new RateLimitProperties(
                true,
                100,
                List.of(),
                new EndpointLimit(1, Duration.ofMinutes(1)),
                new EndpointLimit(2, Duration.ofMinutes(1))
        );
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(props, clock);

        assertThat(limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.1").allowed()).isTrue();
        assertThat(limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.1").allowed()).isFalse();

        // Same IP on retrieval bucket is unaffected.
        assertThat(limiter.tryAcquire(Bucket.DRAFT_RETRIEVAL, "203.0.113.1").allowed()).isTrue();
        assertThat(limiter.tryAcquire(Bucket.DRAFT_RETRIEVAL, "203.0.113.1").allowed()).isTrue();
        assertThat(limiter.tryAcquire(Bucket.DRAFT_RETRIEVAL, "203.0.113.1").allowed()).isFalse();

        // Different IP on creation bucket is unaffected.
        assertThat(limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.2").allowed()).isTrue();
    }

    @Test
    void boundsTrackedClientsByEvictingExpiredAndThenOldestEntries() {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-10T10:00:00Z"));
        RateLimitProperties props = new RateLimitProperties(
                true,
                3,
                List.of(),
                new EndpointLimit(5, Duration.ofMinutes(1)),
                new EndpointLimit(5, Duration.ofMinutes(1))
        );
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(props, clock);

        limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.1");
        clock.advance(Duration.ofSeconds(10));
        limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.2");
        clock.advance(Duration.ofSeconds(10));
        limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.3");
        assertThat(limiter.trackedClientCount(Bucket.DRAFT_CREATION)).isEqualTo(3);

        // Adding a 4th active IP must keep map strictly bounded at maxTrackedClients=3.
        clock.advance(Duration.ofSeconds(10));
        limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.4");
        assertThat(limiter.trackedClientCount(Bucket.DRAFT_CREATION)).isEqualTo(3);

        // Expire older entries and insert a fresh IP -> expired ones cleaned up.
        clock.advance(Duration.ofSeconds(40)); // total 70s: .1 is expired
        limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.5");
        assertThat(limiter.trackedClientCount(Bucket.DRAFT_CREATION)).isLessThanOrEqualTo(3);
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

        void set(Instant next) {
            current.set(next);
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
