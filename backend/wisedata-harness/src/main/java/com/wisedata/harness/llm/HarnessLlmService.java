package com.wisedata.harness.llm;

import com.wisedata.core.model.AiModelRegistry;
import com.wisedata.harness.eval.EvalRecorder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class HarnessLlmService {

    private final AiModelRegistry modelRegistry;
    private final HarnessPromptComposer promptComposer;
    private final EvalRecorder evalRecorder;

    public String completeForAgent(String agentRole, String userMessage, Map<String, Object> knowledgePack,
                                   Map<String, Object> constraints) {
        TokenUsageHolder.reset();
        try {
            String system = promptComposer.buildSystemPreamble(agentRole, knowledgePack, constraints);
            ChatModel chatModel = modelRegistry.getChatModel();
            ChatResponse response = chatModel.call(new Prompt(List.of(
                    new SystemMessage(system),
                    new UserMessage(userMessage != null ? userMessage : "")
            )));
            String text = response.getResult().getOutput().getText();
            recordUsageFromResponse(response, system, userMessage);
            return text != null ? text.trim() : "";
        } catch (Exception e) {
            log.warn("Harness LLM call failed, fallback to rule-based: {}", e.getMessage());
            return null;
        } finally {
            // leave usage in holder for EvalRecorder until pipeline clears
        }
    }

    private void recordUsageFromResponse(ChatResponse response, String system, String user) {
        int prompt = 0;
        int completion = 0;
        String source = "ESTIMATE";
        if (response.getMetadata() != null) {
            Object usage = response.getMetadata().get("usage");
            if (usage instanceof Map<?, ?> map) {
                prompt = intVal(map.get("prompt_tokens"), map.get("inputTokens"));
                completion = intVal(map.get("completion_tokens"), map.get("outputTokens"));
                if (prompt > 0 || completion > 0) {
                    source = "API";
                }
            }
        }
        if (prompt == 0 && completion == 0) {
            prompt = evalRecorder.estimateTokens(system) + evalRecorder.estimateTokens(user);
            completion = 64;
        }
        TokenUsageHolder.add(prompt, completion, source);
    }

    private int intVal(Object... keys) {
        for (Object k : keys) {
            if (k instanceof Number n) {
                return n.intValue();
            }
        }
        return 0;
    }
}