package com.wisedata.core.analytics;

import com.wisedata.core.analytics.graph.AskWorkflowGraphState;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.model.AiModelRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/**
 * Reflexion 式有界反思：把校验/执行错误压缩为可执行的修正要点，写入 plan 反馈。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AskPlanReflectionService {

    private static final int MAX_NOTES = 5;
    private static final Pattern UNKNOWN_COL = Pattern.compile(
            "(?i)(unknown column|column .+ not found|找不到列|字段不存在)");
    private static final Pattern SYNTAX = Pattern.compile("(?i)(syntax error|sql syntax|语法)");
    private static final Pattern AMBIGUOUS = Pattern.compile("(?i)(ambiguous|歧义)");

    private final AnalyticsProperties analyticsProperties;
    private final AiModelRegistry aiModelRegistry;
    private final FlywheelEventRecorder flywheelEventRecorder;
    private final AskLlmCallSupport askLlmCallSupport;

    public void reflectBeforeReplan(AskWorkflowGraphState state) {
        if (!analyticsProperties.isAskPlanReflectionEnabled()) {
            state.setValidationFeedback(buildFeedbackForPlan(state));
            return;
        }
        String executeErr = state.getLastExecuteError();
        String note = ruleInsight(executeErr, "execute");
        if (analyticsProperties.isAskPlanReflectionLlm() && StringUtils.hasText(executeErr)) {
            note = mergeInsight(note, llmReflect(state.getWorkQuestion(), executeErr, "SQL 执行"));
        }
        appendNote(state, note);
        state.setValidationFeedback(buildFeedbackForPlan(state));
        if (state.getExecution() != null) {
            flywheelEventRecorder.recordPlanStage(
                    state.getQuestion(),
                    FlywheelPlanStage.PLAN_REFLECT,
                    state.getExecution());
        }
        AskExploreTraceLog.pipeline("reflect", trim(note));
    }

    public String enrichValidationRetry(AskWorkflowGraphState state, String validationError, int attempt) {
        if (!analyticsProperties.isAskPlanReflectionEnabled() || !StringUtils.hasText(validationError)) {
            return validationError;
        }
        String note = ruleInsight(validationError, "validate");
        if (analyticsProperties.isAskPlanReflectionLlm() && attempt >= 1) {
            note = mergeInsight(note, llmReflect(state.getWorkQuestion(), validationError, "DSL 校验"));
        }
        appendNote(state, note);
        return buildFeedbackForPlan(state);
    }

    public String buildFeedbackForPlan(AskWorkflowGraphState state) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(state.getLastExecuteError())) {
            sb.append("上次 SQL 执行失败，请修正 DSL：\n").append(state.getLastExecuteError().trim());
        }
        if (StringUtils.hasText(state.getLastValidationError())) {
            if (!sb.isEmpty()) {
                sb.append("\n\n");
            }
            sb.append("上次 DSL 校验失败，请修正：\n").append(state.getLastValidationError().trim());
        }
        String reflection = formatReflectionBlock(state.getPlanReflectionNotes());
        if (StringUtils.hasText(reflection)) {
            if (!sb.isEmpty()) {
                sb.append("\n\n");
            }
            sb.append(reflection);
        }
        return sb.isEmpty() ? null : sb.toString();
    }

    private void appendNote(AskWorkflowGraphState state, String note) {
        if (!StringUtils.hasText(note)) {
            return;
        }
        List<String> notes = state.getPlanReflectionNotes();
        if (notes == null) {
            notes = new ArrayList<>();
            state.setPlanReflectionNotes(notes);
        }
        String trimmed = note.trim();
        if (!notes.isEmpty() && notes.getLast().equals(trimmed)) {
            return;
        }
        notes.add(trimmed);
        while (notes.size() > MAX_NOTES) {
            notes.removeFirst();
        }
    }

    static String formatReflectionBlock(List<String> notes) {
        if (notes == null || notes.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("反思要点（请优先落实）：\n");
        int i = 1;
        for (String n : notes) {
            sb.append(i++).append(". ").append(n).append('\n');
        }
        return sb.toString().trim();
    }

    static String ruleInsight(String error, String phase) {
        if (!StringUtils.hasText(error)) {
            return "检查表名、join 键与聚合粒度是否与 catalog 一致。";
        }
        String e = error.trim();
        String lower = e.toLowerCase(Locale.ROOT);
        if (UNKNOWN_COL.matcher(e).find()) {
            return "列名与 catalog 不一致或未经 join 引入；先确认表别名与字段拼写，勿引用未选中的列。";
        }
        if (SYNTAX.matcher(e).find()) {
            return "DSL/SQL 语法有误；检查括号、逗号、函数名与方言（GROUP BY 与 SELECT 对齐）。";
        }
        if (AMBIGUOUS.matcher(e).find()) {
            return "存在歧义列或表；为字段加表别名，或减少多表同名列。";
        }
        if (lower.contains("timeout") || lower.contains("超时")) {
            return "查询过重或缺过滤；增加时间/分区条件，或减少维度笛卡尔积。";
        }
        if (lower.contains("division by zero") || lower.contains("除零")) {
            return "聚合或比率分母可能为 0；用 CASE/NULLIF 保护或改口径。";
        }
        if ("execute".equals(phase)) {
            return "执行层拒绝当前 DSL；对照错误信息调整 join、过滤或度量绑定后重试。";
        }
        return "校验未通过；收紧 filters/维度/measures 使其与证据包 catalog 一致。";
    }

    private static String mergeInsight(String rule, String llm) {
        if (!StringUtils.hasText(llm)) {
            return rule;
        }
        if (!StringUtils.hasText(rule)) {
            return llm;
        }
        if (llm.length() < 200 && !llm.equals(rule)) {
            return rule + " " + llm;
        }
        return rule;
    }

    private String llmReflect(String question, String error, String kind) {
        int timeout = Math.min(12, analyticsProperties.getAskPlanTimeoutSeconds());
        String sys = "你是问数 DSL 复盘助手。根据错误写 1～2 句中文修正要点，不要重复全文错误，不要输出 JSON。";
        String user = "阶段：" + kind + "\n问题：" + (question == null ? "" : question) + "\n错误：\n" + trim(error);
        try {
            String text = askLlmCallSupport.call(() -> aiModelRegistry.getChatModel()
                            .call(new Prompt(List.of(new SystemMessage(sys), new UserMessage(user))))
                            .getResult().getOutput().getText(),
                    timeout);
            return text == null ? "" : text.trim();
        } catch (TimeoutException ex) {
            log.debug("reflect llm timeout");
            return "";
        } catch (Exception ex) {
            log.debug("reflect llm failed: {}", ex.getMessage());
            return "";
        }
    }

    private static String trim(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 500 ? s.substring(0, 497) + "..." : s;
    }
}