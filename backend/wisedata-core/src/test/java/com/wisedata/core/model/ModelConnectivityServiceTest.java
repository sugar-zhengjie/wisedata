package com.wisedata.core.model;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.entity.AiModelConfig;
import com.wisedata.core.mapper.AiModelConfigMapper;
import com.wisedata.core.model.dto.ModelTestResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ModelConnectivityServiceTest {

    @Mock
    private AiModelConfigMapper modelConfigMapper;
    @Mock
    private AiModelFactory aiModelFactory;
    @Mock
    private ChatModel chatModel;
    @Mock
    private EmbeddingModel embeddingModel;

    private ModelConnectivityService service;

    @BeforeEach
    void setUp() {
        ProjectContextHolder.set(new ProjectContext(1L, "default"));
        service = new ModelConnectivityService(modelConfigMapper, aiModelFactory);
    }

    @AfterEach
    void tearDown() {
        ProjectContextHolder.clear();
    }

    @Test
    void chatProbeReturnsText() {
        when(modelConfigMapper.selectById(7L)).thenReturn(config("CHAT"));
        when(aiModelFactory.buildChatModel(any())).thenReturn(chatModel);
        when(chatModel.call(any(Prompt.class))).thenReturn(reply("ok"));

        ModelTestResult result = service.test(7L);

        assertThat(result.getModelType()).isEqualTo("CHAT");
        assertThat(result.getMessage()).contains("ok");
    }

    @Test
    void embeddingProbeReturnsDimensions() {
        when(modelConfigMapper.selectById(8L)).thenReturn(config("EMBEDDING"));
        when(aiModelFactory.buildEmbeddingModel(any())).thenReturn(embeddingModel);
        when(embeddingModel.embed(any(Document.class))).thenReturn(new float[]{0.1f, 0.2f, 0.3f});

        ModelTestResult result = service.test(8L);

        assertThat(result.getModelType()).isEqualTo("EMBEDDING");
        assertThat(result.getMessage()).contains("3");
    }

    @Test
    void rerankProbeRequiresScore() {
        when(modelConfigMapper.selectById(9L)).thenReturn(config("RERANK"));
        when(aiModelFactory.buildChatModel(any())).thenReturn(chatModel);
        when(chatModel.call(any(Prompt.class))).thenReturn(reply("相关度 8"));

        ModelTestResult result = service.test(9L);

        assertThat(result.getModelType()).isEqualTo("RERANK");
        assertThat(result.getMessage()).contains("8");
    }

    @Test
    void rerankProbeRejectsNonScore() {
        when(modelConfigMapper.selectById(9L)).thenReturn(config("RERANK"));
        when(aiModelFactory.buildChatModel(any())).thenReturn(chatModel);
        when(chatModel.call(any(Prompt.class))).thenReturn(reply("无法判断"));

        assertThatThrownBy(() -> service.test(9L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("相关度分数");
    }

    @Test
    void rerankNonJsonErrorMentionsChatNotEmbedding() {
        AiModelConfig config = config("RERANK");
        config.setProvider("OPENAI");
        config.setBaseUrl("https://bad.example/v1/embeddings");
        when(modelConfigMapper.selectById(10L)).thenReturn(config);
        when(aiModelFactory.buildChatModel(any())).thenThrow(
                new RuntimeException("Unexpected character ('<' (code 60)): expected a valid value"));

        assertThatThrownBy(() -> service.test(10L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("RERANK 调用失败")
                .hasMessageContaining("对话补全")
                .doesNotContain("embeddings API");
    }

    @Test
    void rejectsOtherProject() {
        AiModelConfig config = config("CHAT");
        config.setProjectId(2L);
        when(modelConfigMapper.selectById(7L)).thenReturn(config);

        assertThatThrownBy(() -> service.test(7L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("当前项目");
    }

    private static AiModelConfig config(String type) {
        AiModelConfig config = new AiModelConfig();
        config.setId(1L);
        config.setProjectId(1L);
        config.setModelType(type);
        config.setName("probe");
        return config;
    }

    private static ChatResponse reply(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
}
