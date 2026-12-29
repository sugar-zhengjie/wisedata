package com.wisedata.server.config;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.context.UserContextHolder;
import com.wisedata.common.i18n.RequestLocaleHolder;
import com.wisedata.common.observability.RequestMdc;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;

/**
 * 记录每个 API 请求的方法、路径、状态码与耗时，并写入 MDC 供后续日志复用。
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 30)
@RequiredArgsConstructor
public class HttpRequestLoggingFilter extends OncePerRequestFilter {

    private static final Set<String> SKIP_PREFIXES = Set.of(
            "/actuator", "/v3/api-docs", "/swagger-ui", "/favicon.ico");

    private final HttpLoggingProperties properties;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!properties.isEnabled()) {
            return true;
        }
        if (!request.getRequestURI().startsWith("/api/")) {
            return true;
        }
        String uri = request.getRequestURI();
        return SKIP_PREFIXES.stream().anyMatch(uri::startsWith);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String requestId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        RequestMdc.putRequestId(requestId);
        response.setHeader("X-Request-Id", requestId);
        RequestLocaleHolder.set(RequestLocaleHolder.parseAcceptLanguage(request.getHeader("Accept-Language")));

        long start = System.nanoTime();
        int status = HttpServletResponse.SC_OK;
        try {
            enrichContextMdc();
            log.debug("HTTP start {} {}", request.getMethod(), request.getRequestURI());
            filterChain.doFilter(request, response);
            status = response.getStatus();
        } finally {
            enrichContextMdc();
            long durationMs = (System.nanoTime() - start) / 1_000_000L;
            String line = String.format("%s %s status=%d durationMs=%d",
                    request.getMethod(), request.getRequestURI(), status, durationMs);
            if (isWorkflowStepsPoll(request) && properties.isWorkflowStepsAtDebug()) {
                log.debug("HTTP {}", line);
            } else if (status >= 500 || durationMs >= properties.getSlowThresholdMs()) {
                log.warn("HTTP {}", line);
            } else if (status >= 400) {
                log.warn("HTTP {}", line);
            } else {
                log.info("HTTP {}", line);
            }
            RequestMdc.clear();
            RequestLocaleHolder.clear();
        }
    }

    private static boolean isWorkflowStepsPoll(HttpServletRequest request) {
        return "GET".equalsIgnoreCase(request.getMethod())
                && request.getRequestURI() != null
                && request.getRequestURI().contains("/workflow-steps");
    }

    private static void enrichContextMdc() {
        try {
            var project = ProjectContextHolder.get();
            if (project != null) {
                RequestMdc.putProject(project.projectId(), project.projectCode());
            }
        } catch (Exception ignored) {
            /* 未登录或健康检查 */
        }
        RequestMdc.putUser(UserContextHolder.currentUsername());
    }
}