package com.wisedata.core.analytics;

import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 从自然语言问数中提取 ``table.column`` 及简单等值条件。 */
public final class QuestionTableRefParser {

    private static final Pattern QUALIFIED =
            Pattern.compile("[`\"']?([A-Za-z][\\w]*)\\.([A-Za-z][\\w]*)[`\"']?\\s*(?:=\\s*([\\w.+-]+))?");
    private static final Pattern RAW_TABLE =
            Pattern.compile("\\b([\\w]+_raw)\\b", Pattern.CASE_INSENSITIVE);

    private QuestionTableRefParser() {
    }

    public record TableColumnRef(String tableHint, String column, String eqValue) {
    }

    public static List<TableColumnRef> parse(String question) {
        if (!StringUtils.hasText(question)) {
            return List.of();
        }
        Map<String, TableColumnRef> byKey = new LinkedHashMap<>();
        Matcher m = QUALIFIED.matcher(question);
        while (m.find()) {
            String table = m.group(1).trim();
            String col = m.group(2).trim();
            String val = m.group(3) != null ? m.group(3).trim() : null;
            String key = table.toLowerCase(Locale.ROOT) + "." + col.toLowerCase(Locale.ROOT);
            byKey.putIfAbsent(key, new TableColumnRef(table, col, val));
        }
        return new ArrayList<>(byKey.values());
    }

    public static List<String> rawTableMentions(String question) {
        if (!StringUtils.hasText(question)) {
            return List.of();
        }
        LinkedHashSet<String> tables = new LinkedHashSet<>();
        Matcher m = RAW_TABLE.matcher(question);
        while (m.find()) {
            tables.add(m.group(1));
        }
        return List.copyOf(tables);
    }

    public static List<String> distinctTableHints(List<TableColumnRef> refs, List<String> rawMentions) {
        LinkedHashSet<String> hints = new LinkedHashSet<>();
        for (TableColumnRef r : refs) {
            hints.add(r.tableHint());
        }
        hints.addAll(rawMentions);
        return List.copyOf(hints);
    }
}