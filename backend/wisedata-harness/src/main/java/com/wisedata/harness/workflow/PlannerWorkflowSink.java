package com.wisedata.harness.workflow;

import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;

import java.util.Map;

/** 问数规划器写工作流时间线的唯一 Harness 入口（server 规划器不得直接依赖 TimelineService）。 */
public interface PlannerWorkflowSink {

    void updateStep(String sessionId, String stepId, String status, String summary, Map<String, Object> meta);

    void storePlanDraft(String sessionId, WarehouseBuildPlan plan);

    Object getPlanDraft(String sessionId);

    WarehouseBuildPlan planFromDraft(Object draft);
}