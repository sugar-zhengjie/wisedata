package com.wisedata.server.config;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.project.PlatformProjectService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
@RequiredArgsConstructor
public class ProjectContextFilter extends OncePerRequestFilter {

    private final PlatformProjectService platformProjectService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        try {
            PlatformProject project = resolveProject(request);
            ProjectContextHolder.set(new ProjectContext(project.getId(), project.getCode()));
            filterChain.doFilter(request, response);
        } finally {
            ProjectContextHolder.clear();
        }
    }

    private PlatformProject resolveProject(HttpServletRequest request) {
        String codeHeader = request.getHeader("X-Project-Code");
        if (StringUtils.hasText(codeHeader)) {
            return platformProjectService.requireByCode(codeHeader.trim());
        }
        String idHeader = request.getHeader("X-Project-Id");
        if (StringUtils.hasText(idHeader)) {
            try {
                return platformProjectService.requireById(Long.parseLong(idHeader.trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        return platformProjectService.requireById(ProjectContextHolder.DEFAULT_PROJECT_ID);
    }
}