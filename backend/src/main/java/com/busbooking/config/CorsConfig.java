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

    public CorsConfig(AppProperties appProperties, BookingNoStoreInterceptor bookingNoStoreInterceptor) {
        this.appProperties = appProperties;
        this.bookingNoStoreInterceptor = bookingNoStoreInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(bookingNoStoreInterceptor)
                .addPathPatterns("/api/v1/bookings/current");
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
                    .allowedHeaders("Content-Type", "Accept", "Authorization", "X-Booking-Token")
                    .exposedHeaders("X-Booking-Token")
                    .maxAge(3600);
        }
    }
}
