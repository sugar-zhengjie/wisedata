package com.dataagent.etl.agent;

import com.dataagent.common.exception.BizException;
import com.dataagent.core.context.ContextSlotProvider;
import com.dataagent.core.knowledge.BusinessKnowledgeService;
import com.dataagent.core.knowledge.DocumentKnowledgeService;
import com.dataagent.core.knowledge.SchemaVectorService;
import com.dataagent.core.model.AiModelRegistry;
import com.dataagent.etl.agent.dto.NormalizedQueryResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class QueryClarifyNormalizeAgent {

    private static final DateTimeFormatter CURRENT_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AiModelRegistry modelRegistry;
    private final BusinessKnowledgeService businessKnowledgeService;
    private final DocumentKnowledgeService documentKnowledgeService;
    private final SchemaVectorService schemaVectorService;
    private final ContextSlotProvider contextSlotProvider;
    private final ObjectMapper objectMapper;

    /**
     * 澄清并规范化用户自然语言查询，生成下游 ETL 可执行的基准描述。
     *
     * @param userPrompt         用户原始操作描述
     * @param inputSchemaDesc    输入数据集结构 JSON
     * @param inputContextDesc   可用输入数据集上下文 JSON
     * @param inputDatasetIds    输入数据集 ID 列表
     * @param flowId             流程 ID
     * @param nodeId             节点 ID
     * @param sessionId          会话 ID
     * @return 规范化后的查询结果
     */
    public NormalizedQueryResult normalize(String userPrompt, String inputSchemaDesc, String inputContextDesc,
                                           List<Long> inputDatasetIds, Long flowId, Long nodeId, String sessionId) {
        if (userPrompt == null || userPrompt.isBlank()) {
            throw new BizException("user prompt is required for query normalization");
        }

        Long primaryDatasetId = inputDatasetIds != null && !inputDatasetIds.isEmpty()
                ? inputDatasetIds.getFirst() : null;
        List<Document> businessTerms = businessKnowledgeService.searchForContext(userPrompt, 5, inputDatasetIds);
        List<Document> knowledgeDocs = documentKnowledgeService.search(userPrompt, 5, "etl");
        List<Document> schemaHints = schemaVectorService.search(userPrompt, 5, primaryDatasetId);

        String evidence = buildEvidenceBlock(businessTerms, knowledgeDocs, schemaHints);
        String contextSlots = String.valueOf(contextSlotProvider.buildSlots(sessionId, flowId, nodeId));
        String currentTime = LocalDateTime.now().format(CURRENT_TIME_FORMAT);

        String systemText = """
                你是「查询澄清与规范化」专家，负责把用户的自然语言操作描述转化为下游 ETL 可执行的基准描述。

                ## 当前时间
                %s

                ## 输入数据集结构（当前节点主输入）
                %s

                ## 可用输入数据集（含多表 JOIN 时的 storageKey）
                %s

                ## 参考信息 (Evidence)
                %s

                ## 上下文槽位
                %s

                ## 你的任务
                1. **理解与澄清**：理解用户完整意图，消除模糊表达（多轮对话暂不支持，仅基于当前描述）。
                2. **时间转换**：识别相对时间（如「上周」「近7天」「本月」），基于当前时间转换为绝对日期或范围（yyyy-MM-dd）。
                3. **业务术语解析**：结合 Evidence 中的术语映射（含 datasetId/表/字段），将业务术语映射为具体字段、条件或业务含义。
                4. **多表识别**：若涉及关联，在 canonical_query 中明确左表/右表 storageKey 及关联键字段名。
                5. **生成基准**：输出清晰、可执行、无歧义的 canonical_query，供下游清洗 Agent 调用工具使用。

                ## 输出要求
                仅输出一个 JSON 对象，不要 markdown 代码块，格式如下：
                {
                  "original_query": "用户原始描述",
                  "canonical_query": "规范化后的可执行描述",
                  "clarified_intent": "一句话概括意图",
                  "resolved_terms": [{"term":"术语","definition":"含义","mapping":"映射到字段/条件"}],
                  "time_ranges": [{"expression":"原文时间表达","start":"yyyy-MM-dd","end":"yyyy-MM-dd"}],
                  "notes": "仍需用户确认的点，无则空字符串"
                }
                """.formatted(currentTime, nullToEmpty(inputSchemaDesc), nullToEmpty(inputContextDesc), evidence, contextSlots);

        ChatModel chatModel = modelRegistry.getChatModel();
        String rawResponse = chatModel.call(new Prompt(List.of(
                new SystemMessage(systemText),
                new UserMessage(userPrompt)
        ))).getResult().getOutput().getText();

        return parseResult(userPrompt, rawResponse);
    }

    /**
     * 组装业务术语、知识文档与 Schema 检索证据块。
     *
     * @param businessTerms  业务术语文档列表
     * @param knowledgeDocs  知识文档列表
     * @param schemaHints    Schema 检索结果列表
     * @return 格式化的证据文本
     */
    private String buildEvidenceBlock(List<Document> businessTerms, List<Document> knowledgeDocs,
                                      List<Document> schemaHints) {
        StringBuilder sb = new StringBuilder();
        appendSection(sb, "业务术语", businessTerms);
        appendSection(sb, "知识文档", knowledgeDocs);
        appendSection(sb, "Schema", schemaHints);
        return sb.isEmpty() ? "（无）" : sb.toString();
    }

    /**
     * 向证据块追加指定标题的文档列表。
     *
     * @param sb    目标字符串构建器
     * @param title 章节标题
     * @param docs  文档列表
     */
    private void appendSection(StringBuilder sb, String title, List<Document> docs) {
        if (docs == null || docs.isEmpty()) {
            return;
        }
        sb.append("### ").append(title).append("\n");
        for (Document doc : docs) {
            sb.append("- ").append(doc.getText().replace("\n", " ")).append("\n");
        }
    }

    /**
     * 解析 LLM 返回的 JSON 响应为规范化查询结果。
     *
     * @param originalQuery 用户原始查询
     * @param rawResponse   LLM 原始响应文本
     * @return 规范化查询结果，解析失败时回退为原始查询
     */
    private NormalizedQueryResult parseResult(String originalQuery, String rawResponse) {
        try {
            String json = extractJson(rawResponse);
            JsonNode root = objectMapper.readTree(json);
            return NormalizedQueryResult.builder()
                    .originalQuery(textOrDefault(root, "original_query", originalQuery))
                    .canonicalQuery(textOrDefault(root, "canonical_query", originalQuery))
                    .clarifiedIntent(textOrDefault(root, "clarified_intent", ""))
                    .resolvedTerms(parseTerms(root.path("resolved_terms")))
                    .timeRanges(parseTimeRanges(root.path("time_ranges")))
                    .notes(textOrDefault(root, "notes", ""))
                    .build();
        } catch (Exception e) {
            log.warn("Failed to parse normalization JSON, fallback to original query: {}", e.getMessage());
            return NormalizedQueryResult.builder()
                    .originalQuery(originalQuery)
                    .canonicalQuery(originalQuery)
                    .clarifiedIntent(originalQuery)
                    .resolvedTerms(List.of())
                    .timeRanges(List.of())
                    .notes("normalization parse fallback")
                    .build();
        }
    }

    /**
     * 解析 JSON 数组中的已解析术语列表。
     *
     * @param arrayNode 术语 JSON 数组节点
     * @return 已解析术语列表
     */
    private List<NormalizedQueryResult.ResolvedTerm> parseTerms(JsonNode arrayNode) {
        List<NormalizedQueryResult.ResolvedTerm> terms = new ArrayList<>();
        if (!arrayNode.isArray()) {
            return terms;
        }
        for (JsonNode node : arrayNode) {
            terms.add(NormalizedQueryResult.ResolvedTerm.builder()
                    .term(textOrDefault(node, "term", ""))
                    .definition(textOrDefault(node, "definition", ""))
                    .mapping(textOrDefault(node, "mapping", ""))
                    .build());
        }
        return terms;
    }

    /**
     * 解析 JSON 数组中的时间范围列表。
     *
     * @param arrayNode 时间范围 JSON 数组节点
     * @return 时间范围列表
     */
    private List<NormalizedQueryResult.TimeRange> parseTimeRanges(JsonNode arrayNode) {
        List<NormalizedQueryResult.TimeRange> ranges = new ArrayList<>();
        if (!arrayNode.isArray()) {
            return ranges;
        }
        for (JsonNode node : arrayNode) {
            ranges.add(NormalizedQueryResult.TimeRange.builder()
                    .expression(textOrDefault(node, "expression", ""))
                    .start(textOrDefault(node, "start", ""))
                    .end(textOrDefault(node, "end", ""))
                    .build());
        }
        return ranges;
    }

    /**
     * 从 LLM 响应文本中提取 JSON 对象字符串。
     *
     * @param raw 原始响应文本
     * @return 提取出的 JSON 字符串
     */
    private String extractJson(String raw) {
        if (raw == null) {
            return "{}";
        }
        String trimmed = raw.trim();
        int start = trimmed.indexOf('{');
        int end = trimmed.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return trimmed.substring(start, end + 1);
        }
        return trimmed;
    }

    /**
     * 从 JSON 节点读取文本字段，缺失时使用默认值。
     *
     * @param node         JSON 节点
     * @param field        字段名
     * @param defaultValue 默认值
     * @return 字段文本值或默认值
     */
    private String textOrDefault(JsonNode node, String field, String defaultValue) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            return defaultValue;
        }
        return value.asText(defaultValue);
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
