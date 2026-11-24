package com.wisedata.harness.trace;

import com.wisedata.harness.tool.ToolContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class TraceService {

    private final HarnessTraceMapper traceMapper;

    public void recordSpan(String toolName, ToolContext context, long durationMs) {
        if (context == null) {
            return;
        }
        HarnessTraceSpan span = new HarnessTraceSpan();
        span.setSessionId(context.getSessionId());
        span.setAgentType(context.getAgentType() != null ? context.getAgentType().name() : null);
        span.setToolName(toolName);
        span.setDurationMs(durationMs);
        span.setCreatedAt(java.time.LocalDateTime.now());
        try {
            traceMapper.insert(span);
        } catch (Exception e) {
            log.debug("trace persist skipped: {}", e.getMessage());
        }
    }
}