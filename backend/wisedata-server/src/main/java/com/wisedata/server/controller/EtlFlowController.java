package com.wisedata.server.controller;

import com.wisedata.common.enums.RunMode;
import com.wisedata.common.web.R;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.core.entity.EtlJobRun;
import com.wisedata.core.entity.EtlNodeTemplate;
import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.etl.flow.EtlFlowAiService;
import com.wisedata.etl.flow.FlowService;
import com.wisedata.etl.flow.dto.EtlAiDraftRequest;
import com.wisedata.etl.flow.dto.EtlAiDraftResponse;
import com.wisedata.etl.flow.dto.EtlFlowChatRequest;
import com.wisedata.etl.flow.dto.FlowDetailResponse;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import com.wisedata.etl.flow.dto.JobDetailResponse;
import com.wisedata.etl.flow.dto.PreviewResult;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class EtlFlowController {

    private final FlowService flowService;
    private final EtlFlowAiService etlFlowAiService;

    /**
     * 查询全部 ETL 流程列表。
     *
     * @return 流程列表
     */
    @GetMapping("/api/etl/flows")
    public R<List<EtlFlow>> listFlows() {
        return R.ok(flowService.listFlows());
    }

    /**
     * 获取 ETL 流程详情（含节点与连线）。
     *
     * @param id 流程 ID
     * @return 流程详情
     */
    @GetMapping("/api/etl/flows/{id}")
    public R<FlowDetailResponse> getFlow(@PathVariable Long id) {
        return R.ok(flowService.getFlow(id));
    }

    /**
     * 保存或更新 ETL 流程。
     *
     * @param request 流程保存请求体
     * @return 保存后的流程
     */
    @PostMapping("/api/etl/flows")
    public R<EtlFlow> saveFlow(@RequestBody FlowSaveRequest request) {
        return R.ok(flowService.saveFlow(request));
    }

    @PostMapping("/api/etl/flows/{id}/submit")
    public R<EtlFlow> submit(@PathVariable Long id, @RequestParam(defaultValue = "system") String triggerBy) {
        return R.ok(flowService.submitForApproval(id, triggerBy));
    }

    @PostMapping("/api/etl/flows/ai/draft")
    public R<EtlAiDraftResponse> draftFromAi(@RequestBody EtlAiDraftRequest request) {
        return R.ok(etlFlowAiService.draftFromAi(request));
    }

    @PostMapping("/api/etl/flows/{id}/chat")
    public R<EtlAiDraftResponse> chat(@PathVariable Long id, @RequestBody EtlFlowChatRequest request) {
        return R.ok(etlFlowAiService.chat(id, request));
    }

    @GetMapping("/api/etl/flows/{id}/chat/messages")
    public R<List<ConversationMessage>> chatMessages(@PathVariable Long id) {
        return R.ok(etlFlowAiService.listChatMessages(id));
    }

    @PostMapping("/api/etl/flows/{id}/migrate-io")
    public R<FlowDetailResponse> migrateIo(@PathVariable Long id) {
        return R.ok(flowService.migrateToInputOutputModel(id));
    }

    /**
     * 删除指定 ETL 流程。
     *
     * @param id 流程 ID
     * @return 空成功响应
     */
    @DeleteMapping("/api/etl/flows/{id}")
    public R<Void> deleteFlow(@PathVariable Long id) {
        flowService.deleteFlow(id);
        return R.ok();
    }

    /**
     * 查询全部 ETL 节点模板。
     *
     * @return 节点模板列表
     */
    @GetMapping("/api/etl/templates")
    public R<List<EtlNodeTemplate>> listTemplates() {
        return R.ok(flowService.listTemplates());
    }

    /**
     * 以全量模式运行 ETL 流程。
     *
     * @param id        流程 ID
     * @param triggerBy 触发者标识，默认 system
     * @return 作业运行记录
     */
    @PostMapping("/api/etl/flows/{id}/run")
    public R<EtlJobRun> run(@PathVariable Long id, @RequestParam(defaultValue = "system") String triggerBy) {
        return R.ok(flowService.runFlow(id, RunMode.FULL, triggerBy));
    }

    /**
     * 预览整个 ETL 流程的执行结果。
     *
     * @param id 流程 ID
     * @return 预览结果
     */
    @PostMapping("/api/etl/flows/{id}/preview")
    public R<PreviewResult> preview(@PathVariable Long id,
                                    @RequestParam(defaultValue = "false") boolean refresh) {
        return R.ok(flowService.previewFlow(id, refresh));
    }

    /**
     * 预览单个 ETL 节点的执行结果。
     *
     * @param id      流程 ID
     * @param nodeKey 节点键
     * @return 预览结果
     */
    @PostMapping("/api/etl/flows/{id}/nodes/{nodeKey}/preview")
    public R<PreviewResult> previewNode(@PathVariable Long id, @PathVariable String nodeKey) {
        return R.ok(flowService.previewNode(id, nodeKey));
    }

    /**
     * 分页查询 ETL 作业运行记录。
     *
     * 异步重跑到目标节点（含上游），覆盖节点 ETL 数仓表；通过 GET /api/etl/jobs/{runId} 轮询状态。
     */
    @PostMapping("/api/etl/flows/{id}/nodes/{nodeKey}/rerun")
    public R<EtlJobRun> rerunNode(@PathVariable Long id, @PathVariable String nodeKey) {
        return R.ok(flowService.startNodeRerun(id, nodeKey));
    }

    /**
     * @param flowId 可选流程 ID 过滤
     * @param page   页码，默认 1
     * @param size   每页大小，默认 20
     * @return 作业运行列表
     */
    @GetMapping("/api/etl/jobs")
    public R<List<EtlJobRun>> listJobs(@RequestParam(required = false) Long flowId,
                                       @RequestParam(defaultValue = "1") long page,
                                       @RequestParam(defaultValue = "20") long size) {
        return R.ok(flowService.listJobs(flowId, page, size));
    }

    /**
     * 获取 ETL 作业运行详情。
     *
     * @param runId 运行记录 ID
     * @return 作业详情
     */
    @GetMapping("/api/etl/jobs/{runId}")
    public R<JobDetailResponse> getJob(@PathVariable Long runId) {
        return R.ok(flowService.getJob(runId));
    }

    /**
     * 取消正在运行的 ETL 作业。
     *
     * @param runId 运行记录 ID
     * @return 取消状态
     */
    @PostMapping("/api/etl/jobs/{runId}/cancel")
    public R<Map<String, String>> cancel(@PathVariable Long runId) {
        flowService.cancelJob(runId);
        return R.ok(Map.of("status", "cancelled"));
    }
}
