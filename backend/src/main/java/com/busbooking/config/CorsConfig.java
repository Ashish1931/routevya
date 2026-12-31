package com.busbooking.config;

import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private final AppProperties appProperties;
    private final BookingNoStoreInterceptor bookingNoStoreInterceptor;
    private final BookingRateLimitInterceptor bookingRateLimitInterceptor;

    public CorsConfig(
            AppProperties appProperties,
            BookingNoStoreInterceptor bookingNoStoreInterceptor,
            BookingRateLimitInterceptor bookingRateLimitInterceptor
    ) {
        this.appProperties = appProperties;
        this.bookingNoStoreInterceptor = bookingNoStoreInterceptor;
        this.bookingRateLimitInterceptor = bookingRateLimitInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // Order matters: BookingNoStoreInterceptor runs FIRST so every response from
        // /api/v1/bookings/current (including rate-limit 429s) carries Cache-Control: no-store.
        registry.addInterceptor(bookingNoStoreInterceptor)
                .addPathPatterns(
                        BookingRateLimitInterceptor.DRAFT_RETRIEVAL_PATH,
                        BookingRateLimitInterceptor.PAYMENT_PATH
                );
        registry.addInterceptor(bookingRateLimitInterceptor)
                .addPathPatterns(
                        BookingRateLimitInterceptor.DRAFT_CREATION_PATH,
                        BookingRateLimitInterceptor.DRAFT_RETRIEVAL_PATH,
                        BookingRateLimitInterceptor.PAYMENT_PATH,
                        BookingRateLimitInterceptor.PAYMENT_WEBHOOK_PREFIX + "*"
                );
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        List<String> origins = appProperties.cors() != null
                ? appProperties.cors().allowedOrigins()
                : List.of();

        if (!origins.isEmpty()) {
            registry.addMapping("/api/**")
                    .allowedOrigins(origins.toArray(String[]::new))
                    .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                    .allowedHeaders("Content-Type", "Accept", "Authorization", "X-Booking-Token", "Idempotency-Key")
                    .exposedHeaders("X-Booking-Token", "Retry-After")
                    .maxAge(3600);
        }
    }
}
