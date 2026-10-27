package com.dataagent.etl.flow;

import com.dataagent.common.enums.JobRunStatus;
import com.dataagent.common.enums.EtlNodeType;
import com.dataagent.common.enums.RunMode;
import com.dataagent.common.exception.BizException;
import com.dataagent.core.entity.*;
import com.dataagent.core.mapper.*;
import com.dataagent.etl.flow.dto.FlowDetailResponse;
import com.dataagent.etl.flow.dto.FlowSaveRequest;
import com.dataagent.etl.flow.dto.JobDetailResponse;
import com.dataagent.etl.flow.dto.PreviewResult;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FlowService {

    private final EtlFlowMapper flowMapper;
    private final EtlFlowNodeMapper nodeMapper;
    private final EtlFlowEdgeMapper edgeMapper;
    private final EtlNodeTemplateMapper templateMapper;
    private final EtlJobRunMapper jobRunMapper;
    private final EtlNodeRunMapper nodeRunMapper;
    private final EtlNodeDatasetMapper nodeDatasetMapper;
    private final DagExecutionEngine dagExecutionEngine;
    private final ObjectMapper objectMapper;
    private final JobCancellationRegistry cancellationRegistry;

    /**
     * 查询所有 ETL 流程列表。
     *
     * @return 按 ID 降序排列的流程列表
     */
    public List<EtlFlow> listFlows() {
        return flowMapper.selectList(new LambdaQueryWrapper<EtlFlow>().orderByDesc(EtlFlow::getId));
    }

    /**
     * 获取指定流程的详情，含节点与边。
     *
     * @param flowId 流程 ID
     * @return 流程详情响应
     */
    public FlowDetailResponse getFlow(Long flowId) {
        EtlFlow flow = requireFlow(flowId);
        FlowDetailResponse resp = new FlowDetailResponse();
        resp.setId(flow.getId());
        resp.setName(flow.getName());
        resp.setDescription(flow.getDescription());
        resp.setOutputDatasetId(flow.getOutputDatasetId());
        resp.setNodes(nodeMapper.selectList(new LambdaQueryWrapper<EtlFlowNode>().eq(EtlFlowNode::getFlowId, flowId)));
        resp.setEdges(edgeMapper.selectList(new LambdaQueryWrapper<EtlFlowEdge>().eq(EtlFlowEdge::getFlowId, flowId)));
        return resp;
    }

    /**
     * 保存或更新 ETL 流程及其节点、边。
     *
     * @param request 流程保存请求
     * @return 保存后的流程实体
     */
    @Transactional
    public EtlFlow saveFlow(FlowSaveRequest request) {
        EtlFlow flow = new EtlFlow();
        flow.setId(request.getId());
        flow.setName(request.getName());
        flow.setDescription(request.getDescription());
        flow.setOutputDatasetId(request.getOutputDatasetId());
        flow.setEnabled(true);
        flow.setUpdatedAt(LocalDateTime.now());
        if (flow.getId() == null) {
            flow.setVersion(1);
            flow.setCreatedAt(LocalDateTime.now());
            flowMapper.insert(flow);
        } else {
            flowMapper.updateById(flow);
            nodeMapper.delete(new LambdaQueryWrapper<EtlFlowNode>().eq(EtlFlowNode::getFlowId, flow.getId()));
            edgeMapper.delete(new LambdaQueryWrapper<EtlFlowEdge>().eq(EtlFlowEdge::getFlowId, flow.getId()));
        }
        if (request.getNodes() != null) {
            for (var n : request.getNodes()) {
                EtlFlowNode node = new EtlFlowNode();
                node.setFlowId(flow.getId());
                node.setNodeKey(n.getNodeKey());
                node.setNodeName(n.getNodeName());
                node.setNodeType(n.getNodeType() != null ? EtlNodeType.from(n.getNodeType()).name() : EtlNodeType.CLEAN.name());
                node.setPositionX(n.getPositionX());
                node.setPositionY(n.getPositionY());
                node.setInputDatasetRefs(n.getInputDatasetRefs());
                if (n.getTemplateId() != null) {
                    EtlNodeTemplate template = templateMapper.selectById(n.getTemplateId());
                    if (template != null) {
                        node.setPrompt(applyTemplate(template.getFixedPromptTemplate(), n));
                    }
                } else {
                    node.setPrompt(n.getPrompt());
                }
                node.setTemplateId(n.getTemplateId());
                node.setCreatedAt(LocalDateTime.now());
                node.setUpdatedAt(LocalDateTime.now());
                nodeMapper.insert(node);
            }
        }
        if (request.getEdges() != null) {
            Set<String> nodeKeys = request.getNodes() == null ? Set.of()
                    : request.getNodes().stream().map(com.dataagent.etl.flow.dto.FlowNodeRequest::getNodeKey).collect(Collectors.toSet());
            for (var e : request.getEdges()) {
                if (request.getNodes() != null && (!nodeKeys.contains(e.getFromNodeKey()) || !nodeKeys.contains(e.getToNodeKey()))) {
                    throw new BizException("edge references unknown node: " + e.getFromNodeKey() + " -> " + e.getToNodeKey());
                }
                EtlFlowEdge edge = new EtlFlowEdge();
                edge.setFlowId(flow.getId());
                edge.setFromNodeKey(e.getFromNodeKey());
                edge.setToNodeKey(e.getToNodeKey());
                edge.setCreatedAt(LocalDateTime.now());
                edgeMapper.insert(edge);
            }
        }
        return flow;
    }

    /**
     * 删除指定流程及其节点、边。
     *
     * @param flowId 流程 ID
     */
    public void deleteFlow(Long flowId) {
        nodeMapper.delete(new LambdaQueryWrapper<EtlFlowNode>().eq(EtlFlowNode::getFlowId, flowId));
        edgeMapper.delete(new LambdaQueryWrapper<EtlFlowEdge>().eq(EtlFlowEdge::getFlowId, flowId));
        flowMapper.deleteById(flowId);
    }

    /**
     * 查询所有启用的节点模板。
     *
     * @return 节点模板列表
     */
    public List<EtlNodeTemplate> listTemplates() {
        return templateMapper.selectList(new LambdaQueryWrapper<EtlNodeTemplate>()
                .eq(EtlNodeTemplate::getEnabled, true));
    }

    /**
     * 以指定模式运行整个流程。
     *
     * @param flowId    流程 ID
     * @param mode      运行模式
     * @param triggerBy 触发者标识
     * @return 作业运行记录
     */
    public EtlJobRun runFlow(Long flowId, RunMode mode, String triggerBy) {
        return dagExecutionEngine.execute(flowId, mode, triggerBy, null);
    }

    /**
     * 预览整个流程的执行结果。
     *
     * @param flowId 流程 ID
     * @return 预览结果
     */
    public PreviewResult previewFlow(Long flowId) {
        EtlJobRun job = dagExecutionEngine.execute(flowId, RunMode.PREVIEW, "preview", null);
        return buildPreviewResult(job.getId());
    }

    /**
     * 预览指定节点及其上游节点的执行结果。
     *
     * @param flowId  流程 ID
     * @param nodeKey 目标节点键
     * @return 预览结果
     */
    public PreviewResult previewNode(Long flowId, String nodeKey) {
        EtlJobRun job = dagExecutionEngine.execute(flowId, RunMode.PREVIEW, "preview-node", nodeKey);
        return buildPreviewResult(job.getId());
    }

    /**
     * 分页查询作业运行记录。
     *
     * @param flowId 流程 ID，null 表示不限流程
     * @param page   页码
     * @param size   每页大小
     * @return 作业运行记录列表
     */
    public List<EtlJobRun> listJobs(Long flowId, long page, long size) {
        var wrapper = new LambdaQueryWrapper<EtlJobRun>().orderByDesc(EtlJobRun::getId);
        if (flowId != null) {
            wrapper.eq(EtlJobRun::getFlowId, flowId);
        }
        return jobRunMapper.selectPage(new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(page, size), wrapper).getRecords();
    }

    /**
     * 获取作业运行详情，含各节点运行记录。
     *
     * @param runId 作业运行 ID
     * @return 作业详情响应
     */
    public JobDetailResponse getJob(Long runId) {
        EtlJobRun job = jobRunMapper.selectById(runId);
        if (job == null) {
            throw new BizException("job not found");
        }
        JobDetailResponse resp = new JobDetailResponse();
        resp.setJobRun(job);
        resp.setNodeRuns(nodeRunMapper.selectList(new LambdaQueryWrapper<EtlNodeRun>()
                .eq(EtlNodeRun::getJobRunId, runId)
                .orderByAsc(EtlNodeRun::getId)));
        return resp;
    }

    /**
     * 取消正在运行的作业。
     *
     * @param runId 作业运行 ID
     */
    public void cancelJob(Long runId) {
        EtlJobRun job = jobRunMapper.selectById(runId);
        if (job == null) {
            throw new BizException("job not found");
        }
        if (JobRunStatus.RUNNING.name().equals(job.getStatus())) {
            cancellationRegistry.cancel(runId);
            job.setStatus(JobRunStatus.CANCELLED.name());
            job.setFinishedAt(LocalDateTime.now());
            jobRunMapper.updateById(job);
        }
    }

    /**
     * 根据作业运行 ID 构建预览结果链。
     *
     * @param jobRunId 作业运行 ID
     * @return 预览结果
     */
    private PreviewResult buildPreviewResult(Long jobRunId) {
        List<EtlNodeRun> nodeRuns = nodeRunMapper.selectList(new LambdaQueryWrapper<EtlNodeRun>()
                .eq(EtlNodeRun::getJobRunId, jobRunId));
        List<PreviewResult.NodePreview> chain = new ArrayList<>();
        for (EtlNodeRun nr : nodeRuns) {
            EtlNodeDataset nd = nodeDatasetMapper.selectOne(new LambdaQueryWrapper<EtlNodeDataset>()
                    .eq(EtlNodeDataset::getJobRunId, jobRunId)
                    .eq(EtlNodeDataset::getNodeId, nr.getNodeId())
                    .last("LIMIT 1"));
            List<String> columns = List.of();
            List<Map<String, Object>> sample = List.of();
            if (nd != null && nd.getSchemaJson() != null) {
                try {
                    columns = objectMapper.readValue(nd.getSchemaJson(), new TypeReference<List<String>>() {});
                } catch (Exception ignored) {
                }
            }
            if (nd != null && nd.getSampleJson() != null) {
                try {
                    sample = objectMapper.readValue(nd.getSampleJson(), new TypeReference<List<Map<String, Object>>>() {});
                } catch (Exception ignored) {
                }
            }
            chain.add(PreviewResult.NodePreview.builder()
                    .nodeKey(nr.getNodeKey())
                    .columns(columns)
                    .sample(sample)
                    .rowCount(nr.getRowCount())
                    .status(nr.getStatus())
                    .build());
        }
        return PreviewResult.builder().jobRunId(jobRunId).chain(chain).build();
    }

    /**
     * 将模板占位符替换为节点实际值。
     *
     * @param template 模板字符串
     * @param node     节点请求
     * @return 替换后的 prompt 文本
     */
    private String applyTemplate(String template, com.dataagent.etl.flow.dto.FlowNodeRequest node) {
        return template
                .replace("{inputDatasets}", node.getInputDatasetRefs() != null ? node.getInputDatasetRefs() : "")
                .replace("{userPrompt}", node.getPrompt() != null ? node.getPrompt() : "");
    }

    /**
     * 获取流程实体，不存在时抛出业务异常。
     *
     * @param flowId 流程 ID
     * @return 流程实体
     */
    private EtlFlow requireFlow(Long flowId) {
        EtlFlow flow = flowMapper.selectById(flowId);
        if (flow == null) {
            throw new BizException("flow not found");
        }
        return flow;
    }
}
