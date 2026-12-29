package com.wisedata.core.analytics.graph;

import com.wisedata.core.analytics.AnalyticsExecutionService;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AskRunOptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AskWorkflowCoreNodesTest {

    @Mock
    private AnalyticsExecutionService analyticsExecutionService;
    @Mock
    private AskCompileGraphSteps compileSteps;
    @Mock
    private com.wisedata.core.analytics.FlywheelEventRecorder flywheelEventRecorder;
    @Mock
    private com.wisedata.core.config.AnalyticsProperties analyticsProperties;

    @InjectMocks
    private AskWorkflowCoreNodes coreNodes;

    @Test
    void executeSql_recordsAsk() {
        AnalyticsExecution planned = new AnalyticsExecution();
        planned.setSuccess(true);
        planned.setQuery(new com.wisedata.core.analytics.dto.AnalyticsQuery());
        AnalyticsExecution executed = new AnalyticsExecution();
        executed.setSuccess(true);
        when(analyticsExecutionService.executeAfterPlan(eq("q"), eq(planned), any(), any())).thenReturn(executed);

        AskWorkflowGraphState state = AskWorkflowGraphState.builder()
                .question("q")
                .execution(planned)
                .askStartNano(System.nanoTime())
                .build();
        coreNodes.executeSql(state);
        verify(flywheelEventRecorder).recordAsk(eq("q"), eq(executed), any(Long.class), eq(true));
    }
}