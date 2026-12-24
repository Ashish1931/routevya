package com.busbooking.config;

import com.busbooking.service.ClientIpResolver;
import com.busbooking.service.InMemoryRateLimiter;
import com.busbooking.service.InMemoryRateLimiter.Bucket;
import com.busbooking.service.InMemoryRateLimiter.RateLimitDecision;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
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
    public static final String RATE_LIMIT_CODE = "RATE_LIMIT_EXCEEDED";
    public static final String RATE_LIMIT_MESSAGE = "Too many requests. Please try again later.";

    private static final Logger log = LoggerFactory.getLogger(BookingRateLimitInterceptor.class);

    private final RateLimitProperties properties;
    private final ClientIpResolver clientIpResolver;
    private final InMemoryRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;
    private final Clock clock;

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

        if (bucket == Bucket.DRAFT_RETRIEVAL) {
            response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        }
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(decision.retryAfterSeconds()));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        // Log only bucket name and retry window — never tokens, hashes, headers, or PII.
        log.warn("Rate limit exceeded for bucket={} retryAfterSeconds={}", bucket, decision.retryAfterSeconds());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", clock.instant().toString());
        body.put("status", HttpStatus.TOO_MANY_REQUESTS.value());
        body.put("error", "Too Many Requests");
        body.put("code", RATE_LIMIT_CODE);
        body.put("message", RATE_LIMIT_MESSAGE);

        response.getWriter().write(objectMapper.writeValueAsString(body));
        return false;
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
        return null;
    }
}
