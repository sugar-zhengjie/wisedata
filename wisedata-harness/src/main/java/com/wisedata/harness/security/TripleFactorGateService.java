package com.wisedata.harness.security;

import com.wisedata.common.enums.AgentType;
import com.wisedata.core.config.HarnessProperties;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.orchestration.RoutedIntent;
import com.wisedata.harness.persistence.HarnessHumanConfirm;
import com.wisedata.harness.persistence.HarnessHumanConfirmMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 三要素同时命中：不可信输入 + 状态改变 + 敏感数据 → 人为确认。
 */
@Service
@RequiredArgsConstructor
public class TripleFactorGateService {

    private static final List<Pattern> SENSITIVE = List.of(
            Pattern.compile("(?i)password|api[_-]?key|secret|token"),
            Pattern.compile("\\d{17}[\\dXx]"),
            Pattern.compile("(?i)手机号|身份证"));

    private final HarnessProperties harnessProperties;
    private final InputGuardrailService inputGuardrailService;
    private final HarnessHumanConfirmMapper confirmMapper;
    private final ObjectMapper objectMapper;

    public TripleFactorResult evaluate(String sessionId, String principalId, String text, RoutedIntent routed) {
        if (!harnessProperties.getSecurity().isTripleFactorConfirmationEnabled()) {
            return TripleFactorResult.pass();
        }
        boolean untrusted = inputGuardrailService.hasSuspiciousSignals(text);
        boolean stateChange = impliesStateChange(text, routed);
        boolean sensitive = containsSensitive(text);
        if (untrusted && stateChange && sensitive) {
            HarnessHumanConfirm confirm = new HarnessHumanConfirm();
            confirm.setSessionId(sessionId);
            confirm.setPrincipalId(principalId);
            confirm.setStatus("PENDING");
            confirm.setRiskSummary("三要素命中：不可信输入 + 状态改变 + 敏感数据");
            confirm.setCreatedAt(LocalDateTime.now());
            try {
                confirm.setPayloadJson(objectMapper.writeValueAsString(Map.of(
                        "agent", routed.getAgentType().name(),
                        "untrusted", true,
                        "stateChange", true,
                        "sensitive", true)));
            } catch (Exception e) {
                confirm.setPayloadJson("{}");
            }
            try {
                confirmMapper.insert(confirm);
            } catch (Exception ignored) {
            }
            return TripleFactorResult.blocked(
                    "检测到高风险组合，需人工确认后继续（OWASP LLM08）",
                    confirm.getId(),
                    List.of(ConversationEvent.builder()
                            .type("human_confirmation_required")
                            .payload(Map.of(
                                    "confirmationId", confirm.getId(),
                                    "summary", confirm.getRiskSummary()))
                            .build()));
        }
        return TripleFactorResult.pass();
    }

    private boolean impliesStateChange(String text, RoutedIntent routed) {
        if (routed.getAgentType() == AgentType.ETL || routed.getAgentType() == AgentType.CATALOG) {
            return true;
        }
        if (text == null) {
            return false;
        }
        String t = text.toLowerCase(Locale.ROOT);
        return t.contains("删除") || t.contains("drop") || t.contains("摄取") || t.contains("ingest")
                || t.contains("发布") || t.contains("publish") || t.contains("运行");
    }

    private boolean containsSensitive(String text) {
        if (text == null) {
            return false;
        }
        for (Pattern p : SENSITIVE) {
            if (p.matcher(text).find()) {
                return true;
            }
        }
        return false;
    }
}