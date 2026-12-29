package com.wisedata.harness.orchestration;

import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.agent.AgentCommandTypes;
import com.wisedata.common.enums.AgentType;
import com.wisedata.core.warehouse.WarehouseBuildPlanMaps;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.workflow.WorkflowTimelineService;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class WarehouseEtlCommandFactory {

    private WarehouseEtlCommandFactory() {
    }

    public static List<AgentCommand> materializeDraft(WarehouseBuildPlan plan, String question, Long exploreDatasetId) {
        WarehouseBuildPlanMaps.normalizeDatasetIds(plan);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("plan", WorkflowTimelineService.planToMap(plan));
        payload.put("question", question);
        if (exploreDatasetId != null) {
            payload.put("exploreDatasetId", exploreDatasetId.longValue());
        }
        String correlation = UUID.randomUUID().toString();
        AgentCommand cmd = AgentCommand.builder()
                .targetAgent(AgentType.ETL)
                .commandType(AgentCommandTypes.ETL_MATERIALIZE_DRAFT)
                .payload(payload)
                .correlationId(correlation)
                .build();
        return List.of(cmd);
    }

    public static ConversationEvent warehouseEtlEvent(List<AgentCommand> commands) {
        return ConversationEvent.builder()
                .type("warehouse_etl_command")
                .payload(Map.of("commands", commands))
                .build();
    }
}