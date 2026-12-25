package com.wisedata.server.auth;

import com.wisedata.common.context.ProjectAuthContextHolder;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.context.UserContextHolder;
import com.wisedata.core.auth.ProjectAuthorizationService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 25)
@RequiredArgsConstructor
public class ProjectAccessFilter extends OncePerRequestFilter {

    private final ProjectAuthorizationService projectAuthorizationService;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path.startsWith("/api/admin/")) {
            return true;
        }
        if ("/api/auth/login".equals(path) || "/api/auth/me".equals(path) || "/api/auth/projects".equals(path)) {
            return true;
        }
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        try {
            if (UserContextHolder.get() != null) {
                long projectId = ProjectContextHolder.requireProjectId();
                if (!projectAuthorizationService.canAccessProject(projectId)) {
                    response.sendError(HttpStatus.FORBIDDEN.value(), "no access to current project");
                    return;
                }
                projectAuthorizationService.loadProjectAuthContext(projectId);
            } else {
                projectAuthorizationService.loadProjectAuthContext(ProjectContextHolder.requireProjectId());
            }
            filterChain.doFilter(request, response);
        } finally {
            ProjectAuthContextHolder.clear();
        }
    }
}