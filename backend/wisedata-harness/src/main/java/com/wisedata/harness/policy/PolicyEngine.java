package com.wisedata.harness.policy;

import com.wisedata.common.enums.AgentType;
import com.wisedata.harness.tool.ToolContext;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class PolicyEngine {

    private static final Set<String> ANALYTICS_WRITE_TOOLS = Set.of(
            "semantic.publish", "etl.runFlow", "catalog.triggerIngest");

    private static final Set<String> READ_ONLY_QUERY_TOOLS = Set.of(
            "analytics.executeReadOnlyQuery",
            "analytics.previewDataset",
            "analytics.semanticSql",
            "analytics.describeDataset",
            "analytics.pivotDataset");

    private static final String SCOPE_ADMIN = "admin";
    private static final String SCOPE_WRITE = "write";
    private static final String SCOPE_ETL = "etl:run";
    private static final String SCOPE_SEMANTIC = "semantic:publish";

    public PolicyDecision check(String toolName, ToolContext context) {
        if (context == null) {
            return PolicyDecision.builder().allowed(false).reason("missing context").build();
        }
        Set<String> scopes = context.getApiKeyScopes();
        if (scopes != null && !scopes.isEmpty() && !scopes.contains(SCOPE_ADMIN)) {
            if (toolName.contains("triggerIngest") && !scopes.contains(SCOPE_WRITE)) {
                return PolicyDecision.builder().allowed(false).reason("missing write scope").build();
            }
            if (toolName.contains("etl") && !scopes.contains(SCOPE_ETL) && !scopes.contains(SCOPE_WRITE)) {
                return PolicyDecision.builder().allowed(false).reason("missing etl:run scope").build();
            }
            if (toolName.contains("semantic") && toolName.contains("publish")
                    && !scopes.contains(SCOPE_SEMANTIC) && !scopes.contains(SCOPE_WRITE)) {
                return PolicyDecision.builder().allowed(false).reason("missing semantic:publish scope").build();
            }
        }
        if (context.isReadOnly() && ANALYTICS_WRITE_TOOLS.contains(toolName)) {
            return PolicyDecision.builder().allowed(false).reason("read-only session").build();
        }
        if (context.getAgentType() == AgentType.ANALYTICS && toolName.startsWith("semantic.")
                && toolName.contains("publish")) {
            return PolicyDecision.builder().allowed(false).reason("analytics cannot publish semantics").build();
        }
        if (READ_ONLY_QUERY_TOOLS.contains(toolName) && context.getAgentType() == AgentType.ANALYTICS) {
            return PolicyDecision.builder().allowed(true).build();
        }
        return PolicyDecision.builder().allowed(true).build();
    }
}