package com.wisedata.core.analytics.graph;

import org.springframework.util.StringUtils;

public final class AskGraphClarifyMerge {

    private AskGraphClarifyMerge() {
    }

    public static String merge(String baseQuestion, String clarification) {
        if (!StringUtils.hasText(clarification)) {
            return baseQuestion;
        }
        if (!StringUtils.hasText(baseQuestion)) {
            return clarification.trim();
        }
        String c = clarification.trim();
        if (baseQuestion.contains(c)) {
            return baseQuestion;
        }
        return baseQuestion + "\n用户补充：" + c;
    }
}