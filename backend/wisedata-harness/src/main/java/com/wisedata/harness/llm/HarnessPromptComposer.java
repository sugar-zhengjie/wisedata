package com.wisedata.harness.llm;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Component
public class HarnessPromptComposer {

    public String buildSystemPreamble(String agentRole, Map<String, Object> knowledgePack, Map<String, Object> constraints) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是慧数 WiseData AI 智能数据中台中的 ").append(agentRole).append(" 专家。\n");
        sb.append("严格遵守企业 SOP；只读场景禁止 DDL/DML；回答简洁可执行。\n\n");
        if (knowledgePack != null && !knowledgePack.isEmpty()) {
            sb.append("## 企业知识注入\n");
            Object sops = knowledgePack.get("sops");
            if (sops instanceof List<?> list) {
                for (Object o : list) {
                    if (o instanceof Map<?, ?> m) {
                        sb.append("- [").append(m.get("code")).append("] ").append(m.get("title")).append(": ")
                                .append(m.get("content")).append("\n");
                    }
                }
            }
            if (knowledgePack.containsKey("publishedMetricCount")) {
                sb.append("已发布指标数: ").append(knowledgePack.get("publishedMetricCount")).append("\n");
            }
            if (knowledgePack.containsKey("volumeCount")) {
                sb.append("Volume 资产数: ").append(knowledgePack.get("volumeCount")).append("\n");
            }
            Object terms = knowledgePack.get("termSnippets");
            if (terms instanceof List<?> tl && !tl.isEmpty()) {
                sb.append("相关术语: ").append(tl.stream().map(String::valueOf).collect(Collectors.joining(" | "))).append("\n");
            }
            sb.append("\n");
        }
        if (constraints != null && constraints.get("fullContext") instanceof Map<?, ?> ctx) {
            Object mem = ctx.get("longTermMemory");
            if (mem instanceof Map<?, ?> mm && !mm.isEmpty()) {
                sb.append("## 用户长期记忆\n").append(mm).append("\n\n");
            }
            Object win = ctx.get("conversationWindow");
            if (win instanceof com.wisedata.harness.conversation.ConversationContextService.ConversationWindow w
                    && w.compressedSummary() != null && !w.compressedSummary().isBlank()) {
                sb.append("## 更早对话摘要（已压缩）\n").append(w.compressedSummary()).append("\n\n");
            }
        }
        return sb.toString();
    }
}