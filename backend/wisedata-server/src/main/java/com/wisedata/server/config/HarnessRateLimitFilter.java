package com.wisedata.server.config;

import com.wisedata.core.config.HarnessProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
@Order(50)
@RequiredArgsConstructor
public class HarnessRateLimitFilter extends OncePerRequestFilter {

    private static final String HEADER_API_KEY = "X-API-Key";

    private final HarnessProperties harnessProperties;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith("/api/conversation") && !path.startsWith("/api/harness");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        int limit = harnessProperties.getSecurity().getRateLimitPerMinute();
        if (limit <= 0) {
            filterChain.doFilter(request, response);
            return;
        }
        String key = request.getHeader(HEADER_API_KEY);
        if (key == null || key.isBlank()) {
            key = request.getRemoteAddr();
        }
        long windowStart = System.currentTimeMillis() / 60_000;
        String bucketKey = key + ":" + windowStart;
        Window w = windows.computeIfAbsent(bucketKey, k -> new Window());
        int count = w.counter.incrementAndGet();
        if (count > limit) {
            response.sendError(HttpStatus.TOO_MANY_REQUESTS.value(), "rate limit exceeded (OWASP LLM04)");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private static class Window {
        final AtomicInteger counter = new AtomicInteger(0);
    }
}