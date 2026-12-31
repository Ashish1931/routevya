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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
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
                new EndpointLimit(3, Duration.ofSeconds(60)),
                new EndpointLimit(4, Duration.ofSeconds(60))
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
                new EndpointLimit(2, Duration.ofMinutes(1)),
                new EndpointLimit(3, Duration.ofMinutes(1))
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
    void protectsActiveEntriesWhenCapacityIsFullRejectsUntrackedOverflowAndReclaimsAfterExpiry() {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-10T10:00:00Z"));
        RateLimitProperties props = new RateLimitProperties(
                true,
                3,
                List.of(),
                new EndpointLimit(2, Duration.ofMinutes(1)),
                new EndpointLimit(2, Duration.ofMinutes(1)),
                new EndpointLimit(2, Duration.ofMinutes(1))
        );
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(props, clock);

        // Original client A reaches its configured limit (2/2).
        String clientA = "203.0.113.1";
        assertThat(limiter.tryAcquire(Bucket.DRAFT_CREATION, clientA).allowed()).isTrue();
        assertThat(limiter.tryAcquire(Bucket.DRAFT_CREATION, clientA).allowed()).isTrue();
        assertThat(limiter.tryAcquire(Bucket.DRAFT_CREATION, clientA).allowed()).isFalse();

        // Fill remaining active capacity (clients B and C).
        clock.advance(Duration.ofSeconds(10));
        assertThat(limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.2").allowed()).isTrue();
        clock.advance(Duration.ofSeconds(10));
        assertThat(limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.3").allowed()).isTrue();
        assertThat(limiter.trackedClientCount(Bucket.DRAFT_CREATION)).isEqualTo(3);

        // 50 unique untracked IPs attempt to flood/evict active state -> ALL fail safely with 429.
        for (int i = 0; i < 50; i++) {
            RateLimitDecision overflow = limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113." + (100 + i));
            assertThat(overflow.allowed()).isFalse();
            assertThat(overflow.retryAfterSeconds()).isBetween(1L, 40L);
        }

        // Memory strictly bounded; original limited client A MUST still be blocked (state preserved).
        assertThat(limiter.trackedClientCount(Bucket.DRAFT_CREATION)).isEqualTo(3);
        assertThat(limiter.tryAcquire(Bucket.DRAFT_CREATION, clientA).allowed()).isFalse();

        // Independent retrieval bucket is completely unaffected by creation bucket saturation.
        assertThat(limiter.tryAcquire(Bucket.DRAFT_RETRIEVAL, "203.0.113.200").allowed()).isTrue();

        // Once client A's window expires (t = 60s), expired entry is reclaimed and a new IP is admitted.
        clock.set(Instant.parse("2027-01-10T10:01:00Z"));
        assertThat(limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.250").allowed()).isTrue();
        assertThat(limiter.trackedClientCount(Bucket.DRAFT_CREATION)).isEqualTo(3);
    }

    @Test
    void enforcesLimitStrictlyUnderConcurrentRequestsForSameEndpointAndClientIp() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2027-01-10T10:00:00Z"));
        int maxRequests = 5;
        int threads = 16;
        RateLimitProperties props = new RateLimitProperties(
                true,
                100,
                List.of(),
                new EndpointLimit(maxRequests, Duration.ofMinutes(1)),
                new EndpointLimit(maxRequests, Duration.ofMinutes(1)),
                new EndpointLimit(maxRequests, Duration.ofMinutes(1))
        );
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(props, clock);

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger allowed = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();

        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try {
                        assertThat(go.await(5, TimeUnit.SECONDS)).isTrue();
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(ex);
                    }
                    if (limiter.tryAcquire(Bucket.DRAFT_CREATION, "203.0.113.77").allowed()) {
                        allowed.incrementAndGet();
                    } else {
                        rejected.incrementAndGet();
                    }
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(allowed.get()).isEqualTo(maxRequests);
        assertThat(rejected.get()).isEqualTo(threads - maxRequests);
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
