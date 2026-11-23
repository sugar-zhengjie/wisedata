package com.wisedata.server.config;

import com.wisedata.core.config.HarnessProperties;
import com.wisedata.harness.security.ApiKeyScopeHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
@Order(51)
@RequiredArgsConstructor
public class HarnessScopeFilter extends OncePerRequestFilter {

    public static final String ATTR_SCOPES = "harness.apiKeyScopes";

    private static final String HEADER_API_KEY = "X-API-Key";

    private final HarnessProperties harnessProperties;
    private final ApiKeyScopeHolder apiKeyScopeHolder;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String apiKey = request.getHeader(HEADER_API_KEY);
        Set<String> scopes = defaultScopes();
        if (apiKey != null && harnessProperties.getSecurity().getApiKeyScopes() != null) {
            List<String> configured = harnessProperties.getSecurity().getApiKeyScopes().get(apiKey);
            if (configured != null && !configured.isEmpty()) {
                scopes = new HashSet<>(configured);
            }
        }
        request.setAttribute(ATTR_SCOPES, scopes);
        try {
            apiKeyScopeHolder.bind(scopes);
            filterChain.doFilter(request, response);
        } finally {
            apiKeyScopeHolder.clear();
        }
    }

    private Set<String> defaultScopes() {
        return Set.of("read", "write", "admin", "etl:run", "semantic:publish");
    }
}