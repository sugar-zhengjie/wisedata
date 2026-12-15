package com.wisedata.core.model;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.ModelType;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.entity.AiModelConfig;
import com.wisedata.core.mapper.AiModelConfigMapper;
import com.wisedata.core.model.dto.ModelTestResult;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 按模型类型探测已保存配置能否真正调用上游模型。
 */
@Service
@RequiredArgsConstructor
public class ModelConnectivityService {

    private static final Pattern SCORE_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)");
    private static final String CHAT_PROBE = "只回复 ok";
    private static final String EMBED_PROBE = "ping";
    private static final String RERANK_PROBE = """
            你是检索重排器。仅输出 0 到 10 之间的一个数字，表示文档与查询的相关度。
            查询：连通性测试
            文档摘要：用于检查重排模型是否可调用
            """;

    private final AiModelConfigMapper modelConfigMapper;
    private final AiModelFactory aiModelFactory;

    /**
     * 使用当前项目下已保存的配置发起一次最小调用。
     *
     * @param id 模型配置 ID
     * @return 调用摘要
     */
    public ModelTestResult test(Long id) {
        AiModelConfig config = modelConfigMapper.selectById(id);
        if (config == null) {
            throw new BizException("model config not found");
        }
        long projectId = ProjectContextHolder.requireProjectId();
        if (config.getProjectId() != null && !config.getProjectId().equals(projectId)) {
            throw new BizException("模型配置不属于当前项目");
        }
        ModelType type = ModelType.from(config.getModelType());
        try {
            return switch (type) {
                case CHAT -> testChat(config);
                case EMBEDDING -> testEmbedding(config);
                case RERANK -> testRerank(config);
            };
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BizException(type.name() + " 调用失败: " + detail(ex));
        }
    }

    private ModelTestResult testChat(AiModelConfig config) {
        ChatModel model = aiModelFactory.buildChatModel(config);
        String text = chatText(model.call(new Prompt(CHAT_PROBE)));
        if (!StringUtils.hasText(text)) {
            throw new BizException("CHAT 模型返回空内容");
        }
        return new ModelTestResult("CHAT", "CHAT 调用成功: " + abbreviate(text));
    }

    private ModelTestResult testEmbedding(AiModelConfig config) {
        EmbeddingModel model = aiModelFactory.buildEmbeddingModel(config);
        float[] vector = model.embed(new Document(EMBED_PROBE));
        if (vector == null || vector.length == 0) {
            throw new BizException("EMBEDDING 模型返回空向量");
        }
        return new ModelTestResult("EMBEDDING", "EMBEDDING 调用成功，向量维度 " + vector.length);
    }

    private ModelTestResult testRerank(AiModelConfig config) {
        ChatModel model = aiModelFactory.buildChatModel(config);
        String text = chatText(model.call(new Prompt(RERANK_PROBE)));
        Double score = parseScore(text);
        if (score == null) {
            throw new BizException("RERANK 模型未返回 0 到 10 的相关度分数: " + abbreviate(text));
        }
        return new ModelTestResult("RERANK", "RERANK 调用成功，相关度分数 " + score);
    }

    private static String chatText(ChatResponse response) {
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            return null;
        }
        return response.getResult().getOutput().getText();
    }

    private static Double parseScore(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        Matcher matcher = SCORE_PATTERN.matcher(text.trim());
        if (!matcher.find()) {
            return null;
        }
        double value = Double.parseDouble(matcher.group(1));
        if (value < 0 || value > 10) {
            return null;
        }
        return value;
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        String normalized = text.replaceAll("\\s+", " ").trim();
        return normalized.length() > 80 ? normalized.substring(0, 80) + "..." : normalized;
    }

    private static String detail(Throwable ex) {
        Throwable current = ex;
        while (current != null) {
            if (StringUtils.hasText(current.getMessage())) {
                String message = current.getMessage().replaceAll("\\s+", " ").trim();
                return message.length() > 300 ? message.substring(0, 300) : message;
            }
            current = current.getCause();
        }
        return ex.getClass().getSimpleName();
    }
}
