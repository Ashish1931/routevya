package com.busbooking.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Ensures every HTTP response (200, 400, 404, 409, 410, 500) from the sensitive
 * booking-draft retrieval endpoint carries {@code Cache-Control: no-store}.
 * Runs in {@code preHandle} before argument resolution and controller execution
 * so missing-header and exception-handler responses are covered automatically.
 */
@Component
public class BookingNoStoreInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        return true;
    }
}
