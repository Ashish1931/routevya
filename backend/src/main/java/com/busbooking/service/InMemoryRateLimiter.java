package com.busbooking.service;

import com.busbooking.config.RateLimitProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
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
 * expired entries are evicted first; if the map is still at capacity under a flood
 * of distinct IPs, the oldest active entry is evicted to keep heap usage strictly
 * bounded.</p>
 */
@Component
public class InMemoryRateLimiter {

    public enum Bucket {
        DRAFT_CREATION,
        DRAFT_RETRIEVAL
    }

    private final Clock clock;
    private final int maxTrackedClients;
    private final EnumMap<Bucket, BucketState> buckets = new EnumMap<>(Bucket.class);

    public InMemoryRateLimiter(RateLimitProperties properties, Clock clock) {
        this.clock = clock;
        this.maxTrackedClients = properties.maxTrackedClients();
        buckets.put(Bucket.DRAFT_CREATION, new BucketState(properties.draftCreation()));
        buckets.put(Bucket.DRAFT_RETRIEVAL, new BucketState(properties.draftRetrieval()));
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

        private BucketState(RateLimitProperties.EndpointLimit limit) {
            this.maxRequests = limit.maxRequests();
            this.window = limit.window();
        }

        private synchronized RateLimitDecision tryAcquire(String key, Instant now, int maxTrackedClients) {
            WindowEntry existing = entries.get(key);
            if (existing == null) {
                if (entries.size() >= maxTrackedClients) {
                    evictExpiredOrOldest(now, maxTrackedClients);
                }
                entries.put(key, new WindowEntry(now, 1));
                return new RateLimitDecision(true, 0L, Math.max(0, maxRequests - 1));
            }

            Instant windowEnd = existing.windowStart.plus(window);
            if (!now.isBefore(windowEnd)) {
                // Window expired: start a fresh window for this client.
                entries.put(key, new WindowEntry(now, 1));
                return new RateLimitDecision(true, 0L, Math.max(0, maxRequests - 1));
            }

            if (existing.count >= maxRequests) {
                long remainingMillis = Math.max(1L, Duration.between(now, windowEnd).toMillis());
                long retryAfterSeconds = (remainingMillis + 999L) / 1000L;
                return new RateLimitDecision(false, retryAfterSeconds, 0);
            }

            int nextCount = existing.count + 1;
            entries.put(key, new WindowEntry(existing.windowStart, nextCount));
            return new RateLimitDecision(true, 0L, Math.max(0, maxRequests - nextCount));
        }

        private void evictExpiredOrOldest(Instant now, int maxTrackedClients) {
            Iterator<Map.Entry<String, WindowEntry>> iterator = entries.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<String, WindowEntry> entry = iterator.next();
                if (!now.isBefore(entry.getValue().windowStart.plus(window))) {
                    iterator.remove();
                }
            }
            while (entries.size() >= maxTrackedClients) {
                String oldestKey = entries.entrySet().stream()
                        .min(Comparator.comparing(e -> e.getValue().windowStart))
                        .map(Map.Entry::getKey)
                        .orElse(null);
                if (oldestKey == null) {
                    break;
                }
                entries.remove(oldestKey);
            }
        }
    }

    private record WindowEntry(Instant windowStart, int count) {}
}
