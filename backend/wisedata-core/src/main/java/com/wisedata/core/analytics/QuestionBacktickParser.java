package com.wisedata.core.analytics;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 从问题中提取 `` `column = value` `` 等值条件（医药问数常见）。 */
public final class QuestionBacktickParser {

    private static final Pattern BACKTICK_EQ =
            Pattern.compile("`\\s*([a-zA-Z_][a-zA-Z0-9_]*)\\s*=\\s*([^`]+?)\\s*`");

    private QuestionBacktickParser() {
    }

    public record EqPred(String column, String value) {
    }

    public static List<EqPred> parseEquals(String question) {
        List<EqPred> out = new ArrayList<>();
        if (question == null || question.isBlank()) {
            return out;
        }
        Matcher m = BACKTICK_EQ.matcher(question);
        while (m.find()) {
            String col = m.group(1).trim();
            String val = m.group(2).trim();
            if (!col.isEmpty() && !val.isEmpty()) {
                out.add(new EqPred(col, val));
            }
        }
        return out;
    }
}