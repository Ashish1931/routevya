package com.busbooking.config;

import com.busbooking.service.ClientIpResolver;
import com.busbooking.service.InMemoryRateLimiter;
import com.busbooking.service.InMemoryRateLimiter.Bucket;
import com.busbooking.service.InMemoryRateLimiter.RateLimitDecision;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import tools.jackson.databind.ObjectMapper;

/**
 * Enforces configurable per-client-IP rate limits on sensitive booking endpoints:
 * <ul>
 *   <li>{@code POST /api/v1/bookings/drafts}</li>
 *   <li>{@code GET /api/v1/bookings/current}</li>
 * </ul>
 *
 * <p>Registered in {@link CorsConfig} <strong>after</strong>
 * {@link BookingNoStoreInterceptor}, and also sets {@code Cache-Control: no-store}
 * directly on retrieval {@code 429} responses as defense-in-depth.</p>
 */
@Component
public class BookingRateLimitInterceptor implements HandlerInterceptor {

    public static final String DRAFT_CREATION_PATH = "/api/v1/bookings/drafts";
    public static final String DRAFT_RETRIEVAL_PATH = "/api/v1/bookings/current";
    public static final String PAYMENT_PATH = "/api/v1/bookings/current/payments";
    public static final String PAYMENT_WEBHOOK_PREFIX = "/api/v1/payments/webhooks/";
    public static final String RATE_LIMIT_CODE = "RATE_LIMIT_EXCEEDED";
    public static final String RATE_LIMIT_MESSAGE = "Too many requests. Please try again later.";

    static final Duration LOG_SUMMARY_INTERVAL = Duration.ofMinutes(1);
    private static final Logger log = LoggerFactory.getLogger(BookingRateLimitInterceptor.class);

    private final RateLimitProperties properties;
    private final ClientIpResolver clientIpResolver;
    private final InMemoryRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final EnumMap<Bucket, RejectionLogWindow> logWindows = new EnumMap<>(Bucket.class);

    public BookingRateLimitInterceptor(
            RateLimitProperties properties,
            ClientIpResolver clientIpResolver,
            InMemoryRateLimiter rateLimiter,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.properties = properties;
        this.clientIpResolver = clientIpResolver;
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
        this.clock = clock;
        for (Bucket bucket : Bucket.values()) {
            logWindows.put(bucket, new RejectionLogWindow());
        }
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if (!properties.enabled()) {
            return true;
        }

        Bucket bucket = resolveBucket(request);
        if (bucket == null) {
            return true;
        }

        String clientIp = clientIpResolver.resolve(request);
        RateLimitDecision decision = rateLimiter.tryAcquire(bucket, clientIp);
        if (decision.allowed()) {
            return true;
        }

        if (bucket == Bucket.DRAFT_RETRIEVAL || bucket == Bucket.PAYMENT_STATUS || bucket == Bucket.PAYMENT_INITIATION) {
            response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        }
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(decision.retryAfterSeconds()));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        Instant now = clock.instant();
        // Bounded periodic summary per bucket (O(1) memory) to prevent log amplification under floods.
        // Never logs client IP addresses, tokens, hashes, headers, or PII.
        logRateLimitSummaryIfDue(bucket, now, decision.retryAfterSeconds());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", now.toString());
        body.put("status", HttpStatus.TOO_MANY_REQUESTS.value());
        body.put("error", "Too Many Requests");
        body.put("code", RATE_LIMIT_CODE);
        body.put("message", RATE_LIMIT_MESSAGE);

        response.getWriter().write(objectMapper.writeValueAsString(body));
        return false;
    }

    private void logRateLimitSummaryIfDue(Bucket bucket, Instant now, long retryAfterSeconds) {
        RejectionLogWindow window = logWindows.get(bucket);
        LogEmission emission = window.recordRejection(now, LOG_SUMMARY_INTERVAL);
        if (!emission.shouldLog()) {
            return;
        }
        if (emission.suppressedSinceLastLog() > 0) {
            log.warn(
                    "Rate limit active for bucket={} retryAfterSeconds={} suppressedSinceLastLog={}",
                    bucket,
                    retryAfterSeconds,
                    emission.suppressedSinceLastLog()
            );
        } else {
            log.warn(
                    "Rate limit active for bucket={} retryAfterSeconds={}",
                    bucket,
                    retryAfterSeconds
            );
        }
    }

    private record LogEmission(boolean shouldLog, long suppressedSinceLastLog) {}

    private static final class RejectionLogWindow {
        private Instant windowStart;
        private long suppressedCount;

        private synchronized LogEmission recordRejection(Instant now, Duration interval) {
            if (windowStart == null || !now.isBefore(windowStart.plus(interval))) {
                long suppressed = suppressedCount;
                windowStart = now;
                suppressedCount = 0L;
                return new LogEmission(true, suppressed);
            }
            suppressedCount++;
            return new LogEmission(false, 0L);
        }
    }

    private static Bucket resolveBucket(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getServletPath();
        if (path == null || path.isEmpty()) {
            path = request.getRequestURI();
        }
        if (HttpMethod.POST.matches(method) && DRAFT_CREATION_PATH.equals(path)) {
            return Bucket.DRAFT_CREATION;
        }
        if (HttpMethod.GET.matches(method) && DRAFT_RETRIEVAL_PATH.equals(path)) {
            return Bucket.DRAFT_RETRIEVAL;
        }
        if (HttpMethod.POST.matches(method) && PAYMENT_PATH.equals(path)) {
            return Bucket.PAYMENT_INITIATION;
        }
        if (HttpMethod.GET.matches(method) && PAYMENT_PATH.equals(path)) {
            return Bucket.PAYMENT_STATUS;
        }
        if (HttpMethod.POST.matches(method) && path != null && path.startsWith(PAYMENT_WEBHOOK_PREFIX)) {
            return Bucket.PAYMENT_WEBHOOK;
        }
        return null;
    }
}
