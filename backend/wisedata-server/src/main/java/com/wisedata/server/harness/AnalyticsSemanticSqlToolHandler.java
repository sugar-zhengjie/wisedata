package com.wisedata.server.harness;

import com.wisedata.core.analytics.ReadOnlySqlExecutor;
import com.wisedata.core.analytics.SemanticSqlService;
import com.wisedata.harness.tool.ToolHandler;
import com.wisedata.harness.tool.ToolInvocation;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AnalyticsSemanticSqlToolHandler implements ToolHandler {

    private final SemanticSqlService semanticSqlService;
    private final ReadOnlySqlExecutor readOnlySqlExecutor;

    @Override
    public String toolName() {
        return "analytics.semanticSql";
    }

    @Override
    public Object invoke(ToolInvocation invocation) {
        String mode = invocation.getArgs().containsKey("mode")
                ? String.valueOf(invocation.getArgs().get("mode")) : "run";
        String question = String.valueOf(invocation.getArgs().get("question"));
        int limit = invocation.getArgs().containsKey("limit")
                ? ((Number) invocation.getArgs().get("limit")).intValue() : 200;
        if ("translate".equalsIgnoreCase(mode)) {
            return semanticSqlService.translate(question);
        }
        if ("execute".equalsIgnoreCase(mode) && invocation.getArgs().containsKey("sql")) {
            return readOnlySqlExecutor.execute(String.valueOf(invocation.getArgs().get("sql")), limit);
        }
        return semanticSqlService.translateAndRun(question, limit);
    }
}