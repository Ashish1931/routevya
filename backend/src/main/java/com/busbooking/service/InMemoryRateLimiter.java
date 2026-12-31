package com.busbooking.service;

import com.busbooking.config.RateLimitProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Thread-safe, bounded in-memory fixed-window rate limiter keyed independently
 * per endpoint bucket and client IP.
 *
 * <p><strong>Scope:</strong> Applies per JVM process only (not distributed across
 * multiple replicas). When an endpoint map reaches {@code maxTrackedClients},
 * expired entries are reclaimed first. Active rate-limit entries are <strong>never</strong>
 * evicted to admit new IPs; instead, untracked IPs fail safely with {@code 429}
 * ({@code Retry-After} derived from the earliest active window expiration) so
 * high-cardinality IP churn cannot reset existing clients' limits.</p>
 */
@Component
public class InMemoryRateLimiter {

    public enum Bucket {
        DRAFT_CREATION,
        DRAFT_RETRIEVAL,
        PAYMENT_INITIATION,
        PAYMENT_STATUS,
        PAYMENT_WEBHOOK
    }

    private final Clock clock;
    private final int maxTrackedClients;
    private final EnumMap<Bucket, BucketState> buckets = new EnumMap<>(Bucket.class);

    public InMemoryRateLimiter(RateLimitProperties properties, Clock clock) {
        this.clock = clock;
        this.maxTrackedClients = properties.maxTrackedClients();
        buckets.put(Bucket.DRAFT_CREATION, new BucketState(properties.draftCreation()));
        buckets.put(Bucket.DRAFT_RETRIEVAL, new BucketState(properties.draftRetrieval()));
        buckets.put(Bucket.PAYMENT_INITIATION, new BucketState(properties.draftCreation()));
        buckets.put(Bucket.PAYMENT_STATUS, new BucketState(properties.draftRetrieval()));
        buckets.put(Bucket.PAYMENT_WEBHOOK, new BucketState(properties.paymentWebhook()));
    }

    public RateLimitDecision tryAcquire(Bucket bucket, String clientIp) {
        BucketState state = buckets.get(bucket);
        String key = (clientIp == null || clientIp.isBlank()) ? "unknown" : clientIp;
        return state.tryAcquire(key, clock.instant(), maxTrackedClients);
    }

    public int trackedClientCount(Bucket bucket) {
        return buckets.get(bucket).entries.size();
    }

    public record RateLimitDecision(boolean allowed, long retryAfterSeconds, int remaining) {}

    private static final class BucketState {
        private final int maxRequests;
        private final Duration window;
        private final ConcurrentHashMap<String, WindowEntry> entries = new ConcurrentHashMap<>();
        // Conservative lower bound on active window expirations for O(1) full-capacity rejections.
        private Instant earliestWindowEnd;

        private BucketState(RateLimitProperties.EndpointLimit limit) {
            this.maxRequests = limit.maxRequests();
            this.window = limit.window();
        }

        private synchronized RateLimitDecision tryAcquire(String key, Instant now, int maxTrackedClients) {
            WindowEntry existing = entries.get(key);
            if (existing == null) {
                if (entries.size() >= maxTrackedClients) {
                    // Fast path: if no tracked window has expired yet, reject immediately in O(1).
                    if (earliestWindowEnd != null && now.isBefore(earliestWindowEnd)) {
                        return blockedDecision(now, earliestWindowEnd);
                    }
                    evictExpired(now);
                    if (entries.size() >= maxTrackedClients) {
                        Instant retryUntil = earliestWindowEnd != null ? earliestWindowEnd : now.plus(window);
                        return blockedDecision(now, retryUntil);
                    }
                }
                Instant newWindowEnd = now.plus(window);
                entries.put(key, new WindowEntry(now, 1));
                updateEarliestWindowEnd(newWindowEnd);
                return new RateLimitDecision(true, 0L, Math.max(0, maxRequests - 1));
            }

            Instant windowEnd = existing.windowStart.plus(window);
            if (!now.isBefore(windowEnd)) {
                // Window expired: start a fresh window for this client.
                Instant newWindowEnd = now.plus(window);
                entries.put(key, new WindowEntry(now, 1));
                updateEarliestWindowEnd(newWindowEnd);
                return new RateLimitDecision(true, 0L, Math.max(0, maxRequests - 1));
            }

            if (existing.count >= maxRequests) {
                return blockedDecision(now, windowEnd);
            }

            int nextCount = existing.count + 1;
            entries.put(key, new WindowEntry(existing.windowStart, nextCount));
            return new RateLimitDecision(true, 0L, Math.max(0, maxRequests - nextCount));
        }

        private void evictExpired(Instant now) {
            Instant nextEarliest = null;
            Iterator<Map.Entry<String, WindowEntry>> iterator = entries.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<String, WindowEntry> entry = iterator.next();
                Instant entryEnd = entry.getValue().windowStart.plus(window);
                if (!now.isBefore(entryEnd)) {
                    iterator.remove();
                } else if (nextEarliest == null || entryEnd.isBefore(nextEarliest)) {
                    nextEarliest = entryEnd;
                }
            }
            earliestWindowEnd = nextEarliest;
        }

        private void updateEarliestWindowEnd(Instant candidateEnd) {
            if (earliestWindowEnd == null || candidateEnd.isBefore(earliestWindowEnd)) {
                earliestWindowEnd = candidateEnd;
            }
        }

        private static RateLimitDecision blockedDecision(Instant now, Instant retryUntil) {
            long remainingMillis = Math.max(1L, Duration.between(now, retryUntil).toMillis());
            long retryAfterSeconds = (remainingMillis + 999L) / 1000L;
            return new RateLimitDecision(false, retryAfterSeconds, 0);
        }
    }

    private record WindowEntry(Instant windowStart, int count) {}
}
