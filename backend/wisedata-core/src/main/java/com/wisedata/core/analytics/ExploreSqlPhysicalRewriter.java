package com.wisedata.core.analytics;

import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDatasetColumn;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 将探索问数 LLM SQL 中的展示名/别名替换为数仓物理列名（{@link DsDatasetColumn#getColumnName()}）。
 */
@Component
@RequiredArgsConstructor
public class ExploreSqlPhysicalRewriter {

    private final DatasetService datasetService;

    public String rewrite(String sql, Long datasetId) {
        if (!StringUtils.hasText(sql) || datasetId == null) {
            return sql;
        }
        List<DsDatasetColumn> columns = datasetService.listColumnsForAnalytics(datasetId);
        if (columns == null || columns.isEmpty()) {
            return sql;
        }
        String out = sql;
        for (DsDatasetColumn col : columns) {
            if (col == null || !StringUtils.hasText(col.getColumnName())) {
                continue;
            }
            String physical = col.getColumnName().trim();
            String alias = col.getColumnAlias();
            if (StringUtils.hasText(alias) && !alias.trim().equalsIgnoreCase(physical)) {
                out = replaceIdentifier(out, alias.trim(), physical);
            }
        }
        return out;
    }

    private static String replaceIdentifier(String sql, String from, String to) {
        if (!StringUtils.hasText(from) || from.equals(to)) {
            return sql;
        }
        Pattern p = Pattern.compile("(?i)(?<![\\w.`])" + Pattern.quote(from) + "(?![\\w])");
        Matcher m = p.matcher(sql);
        return m.replaceAll(Matcher.quoteReplacement(to));
    }
}