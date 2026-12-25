package com.wisedata.harness.orchestration;

import com.wisedata.harness.config.HarnessIntentProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 通用问数识别：结构信号 + 长度/问号 + 可选配置词条；不绑定临床词表。
 */
@Component
@RequiredArgsConstructor
public class AnalyticsIntentMatcher {

    private static final Pattern HAS_DIGIT = Pattern.compile(".*\\d.*");

    private final HarnessIntentProperties properties;

    public boolean looksLikeAnalytics(String message) {
        if (!StringUtils.hasText(message)) {
            return false;
        }
        if (containsAnyKeyword(message, properties.getAnalyticsKeywords())) {
            return true;
        }
        if (structuralSignals(message)) {
            return true;
        }
        if (substantiveAsk(message)) {
            return true;
        }
        return looksLikeFreshAnalyticsQuestion(message);
    }

    public boolean looksLikeFreshAnalyticsQuestion(String message) {
        if (!StringUtils.hasText(message)) {
            return false;
        }
        HarnessIntentProperties.FreshQuestionHeuristic fq = properties.getFreshQuestion();
        if (fq == null || !fq.isEnabled()) {
            return false;
        }
        String raw = message.trim();
        if (raw.length() >= fq.getMinChars()) {
            return true;
        }
        return (raw.contains("？") || raw.contains("?")) && raw.length() >= fq.getMinCharsWithQuestionMark();
    }

    public boolean looksLikeSmallTalk(String message) {
        if (!StringUtils.hasText(message)) {
            return true;
        }
        String trimmed = message.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (looksLikeAnalytics(message)) {
            return false;
        }
        if (looksLikeEtlSubmit(message) || looksLikeEtlOps(lower)) {
            return false;
        }
        for (String p : properties.getSmallTalkPhrases()) {
            if (!StringUtils.hasText(p)) {
                continue;
            }
            if (lower.contains(p.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        if (lower.matches("^[?？!！。.~～\\s]+$")) {
            return true;
        }
        return trimmed.length() <= 6 && !Character.isDigit(trimmed.charAt(0));
    }

    public boolean defaultToAnalytics() {
        return properties.isDefaultToAnalytics();
    }

    public boolean looksLikeEtlSubmit(String message) {
        if (!StringUtils.hasText(message)) {
            return false;
        }
        String m = message.toLowerCase(Locale.ROOT);
        for (String phrase : properties.getEtlSubmitPhrases()) {
            if (!StringUtils.hasText(phrase)) {
                continue;
            }
            if (m.contains(phrase.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        if (m.contains("提交") && m.contains("#")) {
            return true;
        }
        return m.contains("确认口径") && m.contains("提交");
    }

    public boolean looksLikeEtlOps(String msgLower) {
        if (!StringUtils.hasText(msgLower)) {
            return false;
        }
        HarnessIntentProperties.EtlOpsRouting ops = properties.getEtlOps();
        if (ops == null) {
            return false;
        }
        String msg = msgLower.toLowerCase(Locale.ROOT);
        if (containsAnyKeyword(msg, ops.getKeywords())) {
            return true;
        }
        if (msg.contains("流程") && containsAnyKeyword(msg, ops.getFlowVerbKeywords())) {
            return true;
        }
        return msg.contains("预览") && containsAnyKeyword(msg, ops.getPreviewContextKeywords());
    }

    private boolean structuralSignals(String message) {
        HarnessIntentProperties.StructuralAnalyticsSignals s = properties.getAnalyticsStructural();
        if (s == null) {
            return false;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        if (s.isBacktickField() && message.contains("`")) {
            return true;
        }
        if (s.isRawTableRef() && lower.contains("_raw.")) {
            return true;
        }
        if (s.isFieldUnderscoreWithFilter() && lower.contains("_") && lower.contains("=")) {
            return true;
        }
        return false;
    }

    private boolean substantiveAsk(String message) {
        HarnessIntentProperties.SubstantiveAskHeuristic h = properties.getSubstantiveAsk();
        if (h == null || !h.isEnabled()) {
            return false;
        }
        String raw = message.trim();
        if (raw.length() >= h.getMinChars()) {
            return true;
        }
        if ((raw.contains("？") || raw.contains("?")) && raw.length() >= h.getMinCharsWithQuestionMark()) {
            return true;
        }
        return raw.contains("_") && HAS_DIGIT.matcher(raw).matches();
    }

    private static boolean containsAnyKeyword(String message, List<String> keywords) {
        if (keywords == null || keywords.isEmpty()) {
            return false;
        }
        String msg = message.toLowerCase(Locale.ROOT);
        for (String k : keywords) {
            if (!StringUtils.hasText(k)) {
                continue;
            }
            if (msg.contains(k.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }
}