package com.wisedata.server.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import com.wisedata.common.context.UserContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class ApiKeyAuthFilter extends OncePerRequestFilter {

    private static final String API_KEY_HEADER = "X-API-Key";

    private final SecurityProperties securityProperties;

    /**
     * 判断是否跳过 API Key 校验（未启用或健康检查路径）。
     *
     * @param request HTTP 请求
     * @return 为 true 时跳过过滤
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!securityProperties.isApiKeyEnabled()) {
            return true;
        }
        String path = request.getRequestURI();
        return path.startsWith("/actuator/health") || path.startsWith("/api/auth/");
    }

    /**
     * 校验请求头中的 API Key，不匹配则拒绝访问。
     *
     * @param request     HTTP 请求
     * @param response    HTTP 响应
     * @param filterChain 过滤器链
     * @throws ServletException Servlet 异常
     * @throws IOException      IO 异常
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (UserContextHolder.get() != null) {
            filterChain.doFilter(request, response);
            return;
        }
        String configured = securityProperties.getApiKey();
        if (configured == null || configured.isBlank()) {
            response.sendError(HttpStatus.SERVICE_UNAVAILABLE.value(), "API key is not configured");
            return;
        }
        String provided = request.getHeader(API_KEY_HEADER);
        if (provided == null || provided.isBlank()) {
            provided = request.getParameter("apiKey");
        }
        if (!configured.equals(provided)) {
            response.sendError(HttpStatus.UNAUTHORIZED.value(), "Unauthorized");
            return;
        }
        filterChain.doFilter(request, response);
    }
}
