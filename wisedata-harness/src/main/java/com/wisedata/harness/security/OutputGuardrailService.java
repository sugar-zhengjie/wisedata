package com.wisedata.harness.security;

import com.wisedata.core.config.HarnessProperties;
import com.wisedata.harness.persistence.HarnessGuardrailEvent;
import com.wisedata.harness.persistence.HarnessGuardrailEventMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class OutputGuardrailService {

    private static final Pattern API_KEY_LIKE = Pattern.compile("(?i)(api[_-]?key|secret|password)\\s*[:=]\\s*\\S+");

    private final HarnessProperties harnessProperties;
    private final HarnessGuardrailEventMapper eventMapper;

    public String sanitizeOutput(String sessionId, String text) {
        if (!harnessProperties.getSecurity().isOutputGuardrailEnabled() || text == null) {
            return text;
        }
        String sanitized = text;
        if (API_KEY_LIKE.matcher(sanitized).find()) {
            logEvent(sessionId, "OUTPUT_LEAK", "HIGH", "credential pattern", false);
            sanitized = API_KEY_LIKE.matcher(sanitized).replaceAll("[REDACTED]");
        }
        return sanitized;
    }

    private void logEvent(String sessionId, String ruleId, String severity, String detail, boolean blocked) {
        HarnessGuardrailEvent ev = new HarnessGuardrailEvent();
        ev.setSessionId(sessionId);
        ev.setDirection("OUTPUT");
        ev.setRuleId(ruleId);
        ev.setSeverity(severity);
        ev.setDetail(detail);
        ev.setBlocked(blocked);
        ev.setCreatedAt(LocalDateTime.now());
        try {
            eventMapper.insert(ev);
        } catch (Exception ignored) {
        }
    }
}