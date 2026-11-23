package com.wisedata.harness.security;

import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class ApiKeyScopeHolder {

    private static final Set<String> DEFAULT = Set.of(
            "read", "write", "admin", "etl:run", "semantic:publish");

    private final ThreadLocal<Set<String>> scopes = new ThreadLocal<>();

    public void bind(Set<String> apiKeyScopes) {
        scopes.set(apiKeyScopes != null ? Set.copyOf(apiKeyScopes) : DEFAULT);
    }

    public Set<String> current() {
        Set<String> s = scopes.get();
        return s != null ? s : DEFAULT;
    }

    public void clear() {
        scopes.remove();
    }
}