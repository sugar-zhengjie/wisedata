package com.wisedata.server.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.web.R;
import com.wisedata.core.config.KnowledgeProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 在 Tomcat 解析 multipart 之前拒绝超大直传，避免 500；客户端应走分片上传 API。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
@RequiredArgsConstructor
public class KnowledgeDirectUploadGuardFilter extends OncePerRequestFilter {

    private final KnowledgeProperties knowledgeProperties;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (isDirectKnowledgeDocPost(request)) {
            long len = request.getContentLengthLong();
            long max = knowledgeProperties.getDirectMultipartMaxBytes();
            if (len > max) {
                response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                String msg = "file too large for POST /api/knowledge/docs (max "
                        + max
                        + " bytes). Use chunked upload: POST /api/knowledge/docs/uploads, "
                        + "PUT .../chunks/{index}, POST .../complete";
                response.getWriter().write(objectMapper.writeValueAsString(R.fail(413, msg)));
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private static boolean isDirectKnowledgeDocPost(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        String uri = request.getRequestURI();
        if (uri == null) {
            return false;
        }
        return uri.endsWith("/api/knowledge/docs");
    }
}