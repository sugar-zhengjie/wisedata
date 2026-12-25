package com.wisedata.server.warehouse;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.ConversationSession;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.project.PlatformProjectService;
import com.wisedata.core.warehouse.AnalyticsReadinessService;
import com.wisedata.core.warehouse.dto.AnalyticsReadinessDecision;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.harness.ask.AskWarehousePreferences;
import com.wisedata.harness.conversation.ConversationContextService;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 问数先出结果后，必须生成 ODS→DWD/DWS/ADS 清洗 DAG 并提交（项目 etl_auto_approve 时自动 FULL）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AskWarehouseEtlFollowUpService {

    private static final List<String> DEFAULT_BUILD_LAYERS = List.of("DWD", "DWS", "ADS");

    private final AskReadyProperties askReadyProperties;
    private final AnalyticsReadinessService analyticsReadinessService;
    private final ConversationContextService conversationContextService;
    private final WarehousePlanOrchestrator warehousePlanOrchestrator;
    private final DatasetService datasetService;
    private final HarnessSessionService harnessSessionService;
    private final WorkflowTimelineService workflowTimelineService;
    private final PlatformProjectService platformProjectService;

    /** 在问数主链路中同步调用，确保 DAG 一定生成（不依赖 @Async）。 */
    public void afterAskExecuted(String sessionKey, String question, Long exploreDatasetId) {
        if (!askReadyProperties.isServerWarehousePipeline()) {
            log.debug("ask warehouse pipeline disabled (harness agent chain)");
            return;
        }
        if (!askReadyProperties.isAutoWarehousePipelineAfterAsk()
                || !StringUtils.hasText(sessionKey)
                || !StringUtils.hasText(question)) {
            return;
        }
        ConversationSession session = harnessSessionService.findByKey(sessionKey);
        if (session == null) {
            log.warn("ask warehouse pipeline: session not found {}", sessionKey);
            return;
        }
        boolean contextSetHere = bindProjectContext(session);
        try {
            if (!AskWarehousePreferences.autoCreateWarehouse(harnessSessionService.getSlots(sessionKey))) {
                log.info("ask warehouse pipeline skipped (session preference) session={}", sessionKey);
                return;
            }
            Long odsId = exploreDatasetId != null ? exploreDatasetId : resolveDatasetIdFromSlots(sessionKey);
            runPipeline(sessionKey, question, odsId);
        } catch (Exception ex) {
            String friendly = pipelineErrorMessage(ex);
            log.error("ask warehouse pipeline failed session={}: {}", sessionKey, ex.getMessage(), ex);
            workflowTimelineService.updateStep(sessionKey, "plan", "failed", friendly, Map.of());
            workflowTimelineService.updateStep(sessionKey, "etl_draft", "failed",
                    "自动生成 ETL 失败：" + friendly, Map.of());
        } finally {
            if (contextSetHere) {
                ProjectContextHolder.clear();
            }
        }
    }

    /** @Async 线程无 HTTP 项目头时，按会话所属项目绑定 {@link ProjectContextHolder} */
    private boolean bindProjectContext(ConversationSession session) {
        if (session.getProjectId() == null) {
            return false;
        }
        long projectId = session.getProjectId();
        if (ProjectContextHolder.get() != null && ProjectContextHolder.requireProjectId() == projectId) {
            return false;
        }
        PlatformProject project = platformProjectService.requireById(projectId);
        ProjectContextHolder.set(new ProjectContext(project.getId(), project.getCode()));
        return true;
    }

    @Async("plannerResumeExecutor")
    public void scheduleAfterAskExecuted(String sessionKey, String question, Long exploreDatasetId) {
        afterAskExecuted(sessionKey, question, exploreDatasetId);
    }

    private void runPipeline(String sessionKey, String question, Long exploreDatasetId) {
        if (!askReadyProperties.isAutoWarehousePipelineAfterOdsExplore()
                && isOdsExploreAsk(sessionKey, exploreDatasetId)
                && !AskWarehousePreferences.autoCreateWarehouse(harnessSessionService.getSlots(sessionKey))) {
            skipPipelineForOdsExplore(sessionKey);
            return;
        }
        workflowTimelineService.updateStep(sessionKey, "etl_draft", "pending", "正在生成清洗 DAG…", Map.of());
        workflowTimelineService.updateStep(sessionKey, "approval", "pending", "等待提交审批", Map.of());
        workflowTimelineService.updateStep(sessionKey, "etl_run", "pending", "等待 FULL 运行", Map.of());

        String ragQuery = conversationContextService.resolveRagQuery(sessionKey, question);
        AnalyticsReadinessDecision decision = analyticsReadinessService.evaluate(question, ragQuery);
        WarehouseBuildPlan plan = decision.getPlan();
        if (plan == null) {
            plan = WarehouseBuildPlan.builder().action("PARTIAL").build();
        }

        forceOdsToWarehouseLayers(plan, exploreDatasetId);

        workflowTimelineService.updateStep(sessionKey, "clarify", "skipped", "问数口径已识别", Map.of());
        workflowTimelineService.storePlanDraft(sessionKey, plan);

        List<String> buildLayers = plan.getBuildLayers();
        if (buildLayers == null || buildLayers.isEmpty()) {
            buildLayers = plan.getMissingLayers();
        }

        boolean onlyOds = DatasetLayer.ODS.name().equalsIgnoreCase(plan.getStartLayer());
        boolean mustBuild = buildLayers != null && !buildLayers.isEmpty();

        if (!mustBuild && !onlyOds
                && "REUSE".equalsIgnoreCase(plan.getAction())
                && hasAnalyticLayer(plan)) {
            workflowTimelineService.updateStep(sessionKey, "plan", "success",
                    "复用分层 " + (plan.getReuseDatasetByLayer() != null ? plan.getReuseDatasetByLayer().keySet() : ""),
                    Map.of("action", "REUSE"));
            workflowTimelineService.updateStep(sessionKey, "etl_draft", "skipped", "DWD+ 已存在", Map.of());
            workflowTimelineService.updateStep(sessionKey, "approval", "skipped", null, Map.of());
            workflowTimelineService.updateStep(sessionKey, "etl_run", "skipped", null, Map.of());
            log.info("ask pipeline skip ETL: analytic layers ready session={}", sessionKey);
            return;
        }

        if (!mustBuild) {
            if (onlyOds || exploreDatasetId != null) {
                plan.setBuildLayers(new ArrayList<>(DEFAULT_BUILD_LAYERS));
                plan.setMissingLayers(new ArrayList<>(DEFAULT_BUILD_LAYERS));
                plan.setAction("PARTIAL");
                mustBuild = true;
            }
        }

        if (!mustBuild) {
            failPlan(sessionKey, "无法推断需加工分层，请确认 ODS 已注册");
            return;
        }

        if (!"PARTIAL".equalsIgnoreCase(plan.getAction()) && !"FULL".equalsIgnoreCase(plan.getAction())) {
            plan.setAction(plan.getReuseDatasetByLayer() == null || plan.getReuseDatasetByLayer().isEmpty()
                    ? "FULL" : "PARTIAL");
        }

        buildLayers = plan.getBuildLayers();
        workflowTimelineService.updateStep(sessionKey, "plan", "running",
                "入仓 " + String.join("→", buildLayers), Map.of("action", plan.getAction()));
        workflowTimelineService.updateStep(sessionKey, "plan", "success", planSummary(plan), Map.of());

        log.info("ask pipeline materialize ETL session={} startDs={} layers={}",
                sessionKey, plan.getStartDatasetId(), buildLayers);
        warehousePlanOrchestrator.materializeSubmitAndRunPipeline(plan, question, sessionKey, true);
    }

  /**
     * 探索问数落在 ODS 时，强制走 ODS→DWD/DWS/ADS，禁止误判为 REUSE 而跳过 ETL。
     */
    private void forceOdsToWarehouseLayers(WarehouseBuildPlan plan, Long exploreDatasetId) {
        if (exploreDatasetId == null) {
            return;
        }
        DsDataset ds = loadDataset(exploreDatasetId);
        if (ds == null) {
            return;
        }
        plan.setStartDatasetId(ds.getId());
        plan.setStartLayer(ds.getLayer() != null ? ds.getLayer() : DatasetLayer.ODS.name());
        plan.setNeedClarify(false);

        if (!DatasetLayer.ODS.name().equalsIgnoreCase(ds.getLayer())) {
            return;
        }

        plan.setAction("PARTIAL");
        List<String> targets = plan.getTargetLayers() != null && !plan.getTargetLayers().isEmpty()
                ? plan.getTargetLayers()
                : DEFAULT_BUILD_LAYERS;
        List<String> toBuild = new ArrayList<>();
        for (String layer : targets) {
            if (!DatasetLayer.ODS.name().equalsIgnoreCase(layer)) {
                toBuild.add(layer);
            }
        }
        if (toBuild.isEmpty()) {
            toBuild = new ArrayList<>(DEFAULT_BUILD_LAYERS);
        }
        plan.setBuildLayers(toBuild);
        plan.setMissingLayers(toBuild);
    }

    private Long resolveDatasetIdFromSlots(String sessionKey) {
        Object raw = harnessSessionService.getSlots(sessionKey).get("analyticsQuery");
        if (raw instanceof Map<?, ?> m && m.get("datasetId") != null) {
            try {
                return Long.parseLong(m.get("datasetId").toString());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        Object active = harnessSessionService.getSlots(sessionKey).get("activeDatasetId");
        if (active != null) {
            try {
                return Long.parseLong(active.toString());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private void failPlan(String sessionKey, String message) {
        log.warn("ask pipeline aborted session={}: {}", sessionKey, message);
        workflowTimelineService.updateStep(sessionKey, "plan", "failed", message, Map.of());
    }

    private static boolean hasAnalyticLayer(WarehouseBuildPlan plan) {
        if (plan.getStartLayer() == null) {
            return false;
        }
        return !DatasetLayer.ODS.name().equalsIgnoreCase(plan.getStartLayer());
    }

    private static String planSummary(WarehouseBuildPlan plan) {
        String layers = plan.getBuildLayers() != null ? String.join("→", plan.getBuildLayers()) : "";
        return plan.getAction() + (layers.isEmpty() ? "" : " · " + layers);
    }

    private DsDataset loadDataset(Long id) {
        try {
            return datasetService.getById(id);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private boolean isOdsExploreAsk(String sessionKey, Long exploreDatasetId) {
        Object raw = harnessSessionService.getSlots(sessionKey).get("analyticsQuery");
        if (raw instanceof Map<?, ?> query) {
            Object explore = query.get("exploreQuery");
            if (Boolean.TRUE.equals(explore) || "true".equalsIgnoreCase(String.valueOf(explore))) {
                return true;
            }
            Object override = query.get("exploreSqlOverride");
            if (override != null && StringUtils.hasText(override.toString())) {
                return true;
            }
        }
        if (exploreDatasetId != null) {
            DsDataset ds = loadDataset(exploreDatasetId);
            return ds != null && DatasetLayer.ODS.name().equalsIgnoreCase(ds.getLayer());
        }
        return false;
    }

    private void skipPipelineForOdsExplore(String sessionKey) {
        workflowTimelineService.updateStep(sessionKey, "plan", "skipped",
                "探索问数已在 ODS 出数，已跳过自动建仓（可在配置开启 wisedata.ask.auto-warehouse-pipeline-after-ods-explore）",
                Map.of("reason", "ods_explore"));
        workflowTimelineService.updateStep(sessionKey, "etl_draft", "skipped", "无需生成清洗 DAG", Map.of());
        workflowTimelineService.updateStep(sessionKey, "approval", "skipped", null, Map.of());
        workflowTimelineService.updateStep(sessionKey, "etl_run", "skipped", null, Map.of());
        log.info("ask warehouse pipeline skipped (ODS explore) session={}", sessionKey);
    }

    private static String pipelineErrorMessage(Exception ex) {
        String msg = ex.getMessage();
        if (msg == null) {
            msg = ex.getClass().getSimpleName();
        }
        if (msg.contains("429") || msg.contains("request limit")) {
            return "大模型 API 限流（约 60 次/分钟），已中止自动建仓。"
                    + "若问数图表已出可忽略；需入仓请稍后重试，或将 wisedata.ask.auto-warehouse-pipeline-after-ask 设为 false。";
        }
        return msg;
    }
}