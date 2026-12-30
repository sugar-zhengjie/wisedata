package com.wisedata.etl.agent;

import com.wisedata.common.exception.BizException;
import com.wisedata.common.util.StTemplateEscape;
import com.wisedata.core.context.ContextSlotProvider;
import com.wisedata.core.knowledge.BusinessKnowledgeService;
import com.wisedata.core.knowledge.DocumentKnowledgeService;
import com.wisedata.core.knowledge.SchemaVectorService;
import com.wisedata.core.config.EtlProperties;
import com.wisedata.core.model.AiModelRegistry;
import com.wisedata.etl.tools.EtlTransformTools;
import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import com.wisedata.core.agent.WiseDataReactAgentLimits;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.document.Document;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class EtlCleanAgent {

    private static final String AGENT_NAME = "etl_clean_agent";

    private final AiModelRegistry modelRegistry;
    private final BusinessKnowledgeService businessKnowledgeService;
    private final DocumentKnowledgeService documentKnowledgeService;
    private final SchemaVectorService schemaVectorService;
    private final ContextSlotProvider contextSlotProvider;
    private final ApplicationContext applicationContext;
    private final EtlProperties etlProperties;

    /**
     * 执行 ETL 清洗节点，调用 ReAct Agent 完成数据清洗任务。
     *
     * @param userPrompt         规范化后的用户查询描述
     * @param inputSchemaDesc    输入数据集结构 JSON
     * @param inputContextDesc   可用输入数据集上下文 JSON
     * @param inputDatasetIds    输入数据集 ID 列表
     * @param storageKey         当前节点临时数据集存储键
     * @param flowId             流程 ID
     * @param nodeId             节点 ID
     * @param sessionId          会话 ID
     * @return Agent 执行结果文本
     */
    public String executeNode(String userPrompt, String inputSchemaDesc, String inputContextDesc,
                              List<Long> inputDatasetIds, String storageKey,
                              Long flowId, Long nodeId, String sessionId) {
        EtlTransformTools tools = applicationContext.getBean(EtlTransformTools.class);
        tools.bindContext(storageKey);

        Long primaryDatasetId = inputDatasetIds != null && !inputDatasetIds.isEmpty()
                ? inputDatasetIds.getFirst() : null;
        List<Document> evidence = documentKnowledgeService.search(userPrompt, 5, "etl");
        List<Document> terms = businessKnowledgeService.searchForContext(userPrompt, 5, inputDatasetIds);
        List<Document> schemaHints = schemaVectorService.search(userPrompt, 5, primaryDatasetId);
        var contextSlots = contextSlotProvider.buildSlots(sessionId, flowId, nodeId);

        String evidenceText = evidence.stream().map(Document::getText).collect(Collectors.joining("\n"));
        String termsText = terms.stream().map(Document::getText).collect(Collectors.joining("\n"));
        String schemaText = schemaHints.stream().map(Document::getText).collect(Collectors.joining("\n"));

        String instruction = """
                你是 ETL 数据清洗 Agent。你将收到经「查询澄清与规范化」阶段处理后的 canonical_query，请严格按该描述调用工具完成清洗。
                当前主输入 storageKey：%s
                输入数据集结构：%s
                可用输入数据集（多表 JOIN 时使用 listAvailableDatasets 查看 storageKey）：%s
                业务术语（含字段映射）：%s
                Schema 检索：%s
                相关知识：%s
                上下文槽位：%s
                规则：
                1. 先 listAvailableDatasets 或 previewSample 确认字段与 storageKey；
                2. 关联多表时使用 joinDatasets(otherStorageKey, leftKey, rightKey, joinType)；
                3. 字段名必须与 Schema 中一致；
                4. 每次只完成当前节点任务。
                """.formatted(
                StTemplateEscape.escape(storageKey),
                StTemplateEscape.escape(inputSchemaDesc),
                StTemplateEscape.escape(nullToEmpty(inputContextDesc)),
                StTemplateEscape.escape(termsText),
                StTemplateEscape.escape(schemaText),
                StTemplateEscape.escape(evidenceText),
                StTemplateEscape.escape(String.valueOf(contextSlots)));

        var agentBuilder = ReactAgent.builder()
                .name(AGENT_NAME)
                .description("ETL data cleaning agent with ReAct reasoning and tool execution")
                .model(modelRegistry.getChatModel())
                .instruction(instruction)
                .methodTools(tools);
        WiseDataReactAgentLimits.apply(
                agentBuilder,
                etlProperties.getCleanAgentMaxSteps(),
                etlProperties.isCleanAgentCheckpointEnabled());
        ReactAgent agent = agentBuilder.build();
        String threadId = (sessionId == null ? "etl" : sessionId)
                + ":etl:" + (flowId == null ? 0 : flowId)
                + ":" + (nodeId == null ? 0 : nodeId);
        RunnableConfig config = RunnableConfig.builder().threadId(threadId).build();

        try {
            AssistantMessage response = agent.call(new UserMessage(StTemplateEscape.escape(userPrompt)), config);
            return response.getText();
        } catch (GraphRunnerException e) {
            throw new BizException(WiseDataReactAgentLimits.userFacingLimitMessage("ETL 清洗 Agent", e));
        }
    }

    /**
     * 将 null 值转为空 JSON 数组字符串。
     *
     * @param value 原始字符串
     * @return 非 null 时返回原值，否则返回 "[]"
     */
    private String nullToEmpty(String value) {
        return value == null ? "[]" : value;
    }
}
