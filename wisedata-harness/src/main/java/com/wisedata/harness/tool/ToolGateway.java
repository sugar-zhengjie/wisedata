package com.wisedata.harness.tool;

import com.wisedata.common.exception.BizException;
import com.wisedata.harness.policy.PolicyDecision;
import com.wisedata.harness.policy.PolicyEngine;
import com.wisedata.harness.security.GuardrailResult;
import com.wisedata.harness.security.ObOService;
import com.wisedata.harness.security.SqlSafetyChecker;
import com.wisedata.harness.trace.TraceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ToolGateway {

    private final PolicyEngine policyEngine;
    private final TraceService traceService;
    private final SqlSafetyChecker sqlSafetyChecker;
    private final ObOService oboService;
    private final List<ToolHandler> handlers;

    private Map<String, ToolHandler> handlerMap() {
        return handlers.stream().collect(Collectors.toMap(ToolHandler::toolName, Function.identity(), (a, b) -> a));
    }

    public Object invoke(ToolInvocation invocation) {
        PolicyDecision decision = policyEngine.check(invocation.getToolName(), invocation.getContext());
        if (!decision.isAllowed()) {
            throw new BizException("policy denied: " + decision.getReason());
        }
        if (invocation.getContext() != null) {
            oboService.assertToolPrincipal(
                    invocation.getContext().getPrincipalId(),
                    invocation.getContext().getPrincipalId());
        }
        if (invocation.getArgs() != null) {
            for (Map.Entry<String, Object> e : invocation.getArgs().entrySet()) {
                if (e.getKey().toLowerCase().contains("sql") || "query".equals(e.getKey())) {
                    GuardrailResult sql = sqlSafetyChecker.checkSqlFragment(String.valueOf(e.getValue()));
                    if (!sql.isAllowed()) {
                        throw new BizException("sql safety: " + sql.getMessage());
                    }
                }
            }
        }
        long start = System.currentTimeMillis();
        try {
            ToolHandler handler = handlerMap().get(invocation.getToolName());
            if (handler == null) {
                throw new BizException("unknown tool: " + invocation.getToolName());
            }
            return handler.invoke(invocation);
        } finally {
            traceService.recordSpan(invocation.getToolName(), invocation.getContext(), System.currentTimeMillis() - start);
        }
    }
}