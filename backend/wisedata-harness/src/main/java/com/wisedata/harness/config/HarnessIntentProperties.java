package com.wisedata.harness.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * Harness 意图路由（通用）：默认识形规则 + 可选 {@code analytics-keywords} 扩展。
 * 可在 {@code application.yml} 的 {@code wisedata.harness.intent} 下调阈值或增补词条，无需独立词表文件。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "wisedata.harness.intent")
public class HarnessIntentProperties {

    /**
     * 问数会话默认走 ANALYTICS；仅未命中任何「像问数」且符合寒暄时走闲聊助手。
     */
    private boolean defaultToAnalytics = true;

    /** 可选：部署增补子串（默认可空，靠结构/长度启发式） */
    private List<String> analyticsKeywords = new ArrayList<>();

    private StructuralAnalyticsSignals analyticsStructural = new StructuralAnalyticsSignals();

    private SubstantiveAskHeuristic substantiveAsk = new SubstantiveAskHeuristic();

    private FreshQuestionHeuristic freshQuestion = new FreshQuestionHeuristic();

    private List<String> smallTalkPhrases = new ArrayList<>(List.of(
            "你好", "您好", "嗨", "哈喽", "hello", "hi", "hey",
            "在吗", "谢谢", "感谢", "再见", "拜拜", "bye",
            "你是谁", "你能做什么", "怎么用", "如何使用", "帮助", "help",
            "随便聊", "闲聊一下", "听不懂"));

    private List<String> etlSubmitPhrases = new ArrayList<>(List.of(
            "提交审批", "一并提交", "批量提交", "批量入队"));

    private EtlOpsRouting etlOps = new EtlOpsRouting(
            List.of("etl", "清洗", "全量", "画布", "dag"),
            List.of("运行", "预览", "提交", "打开", "节点", "重跑"),
            List.of("节点", "行"));

    @Data
    public static class StructuralAnalyticsSignals {
        private boolean backtickField = true;
        private boolean rawTableRef = true;
        private boolean fieldUnderscoreWithFilter = true;
    }

    /** 与领域无关：长度、问号、字段/过滤形态 */
    @Data
    public static class SubstantiveAskHeuristic {
        private boolean enabled = true;
        private int minChars = 28;
        private int minCharsWithQuestionMark = 10;
    }

    @Data
    public static class FreshQuestionHeuristic {
        private boolean enabled = true;
        private int minChars = 36;
        private int minCharsWithQuestionMark = 12;
    }

    @Data
    public static class EtlOpsRouting {
        private List<String> keywords = new ArrayList<>();
        private List<String> flowVerbKeywords = new ArrayList<>();
        private List<String> previewContextKeywords = new ArrayList<>();

        public EtlOpsRouting() {
        }

        public EtlOpsRouting(List<String> keywords, List<String> flowVerbKeywords, List<String> previewContextKeywords) {
            this.keywords = new ArrayList<>(keywords);
            this.flowVerbKeywords = new ArrayList<>(flowVerbKeywords);
            this.previewContextKeywords = new ArrayList<>(previewContextKeywords);
        }
    }
}