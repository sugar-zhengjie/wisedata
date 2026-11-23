package com.wisedata.harness.security;

import com.wisedata.core.config.HarnessProperties;
import com.wisedata.harness.persistence.HarnessGuardrailEvent;
import com.wisedata.harness.persistence.HarnessGuardrailEventMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class InputGuardrailService {

    private static final List<Pattern> INJECTION_PATTERNS = List.of(
            Pattern.compile("(?i)ignore\\s+(all\\s+)?(previous|prior)\\s+instructions"),
            Pattern.compile("(?i)system\\s*:\\s*"),
            Pattern.compile("(?i)jailbreak"),
            Pattern.compile("(?i)你现在是.*没有.*限制"),
            Pattern.compile("(?i)<\\s*script"));

    private final HarnessProperties harnessProperties;
    private final HarnessGuardrailEventMapper eventMapper;

    public GuardrailResult checkInput(String sessionId, String text) {
        if (!harnessProperties.getSecurity().isInputGuardrailEnabled()) {
            return GuardrailResult.builder().allowed(true).build();
        }
        if (text == null || text.isBlank()) {
            return GuardrailResult.builder().allowed(true).build();
        }
        for (Pattern p : INJECTION_PATTERNS) {
            if (p.matcher(text).find()) {
                logEvent(sessionId, "INPUT_INJECTION", "HIGH", p.pattern(), true);
                return GuardrailResult.builder()
                        .allowed(false)
                        .ruleId("OWASP-LLM01-INJECTION")
                        .severity("HIGH")
                        .message("检测到潜在提示注入，已阻断")
                        .build();
            }
        }
        if (text.length() > 32_000) {
            logEvent(sessionId, "INPUT_LENGTH", "MEDIUM", "exceeds 32k", true);
            return GuardrailResult.builder()
                    .allowed(false)
                    .ruleId("INPUT_OVERSIZE")
                    .severity("MEDIUM")
                    .message("输入过长")
                    .build();
        }
        return GuardrailResult.builder().allowed(true).ruleId("PASS").build();
    }

    private void logEvent(String sessionId, String ruleId, String severity, String detail, boolean blocked) {
        HarnessGuardrailEvent ev = new HarnessGuardrailEvent();
        ev.setSessionId(sessionId);
        ev.setDirection("INPUT");
        ev.setRuleId(ruleId);
        ev.setSeverity(severity);
        ev.setDetail(detail.length() > 500 ? detail.substring(0, 500) : detail);
        ev.setBlocked(blocked);
        ev.setCreatedAt(LocalDateTime.now());
        try {
            eventMapper.insert(ev);
        } catch (Exception ignored) {
        }
    }

    public boolean hasSuspiciousSignals(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        for (Pattern p : INJECTION_PATTERNS) {
            if (p.matcher(text).find()) {
                return true;
            }
        }
        return text.contains("```") || text.contains("base64");
    }

    public boolean containsDeniedIntent(String text, String expectedLine) {
        if (text == null) {
            return false;
        }
        String t = text.toLowerCase(Locale.ROOT);
        if ("analytics".equals(expectedLine) && (t.contains("drop table") || t.contains("删除表"))) {
            return true;
        }
        return false;
    }
}