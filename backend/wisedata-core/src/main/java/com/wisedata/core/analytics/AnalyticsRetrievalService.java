package com.wisedata.core.analytics;

import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.knowledge.SchemaVectorService;
import com.wisedata.core.semantic.MetricCatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class AnalyticsRetrievalService {

    private static final Pattern FIELD_IN_DOC = Pattern.compile("字段:([\\w\\u4e00-\\u9fff]+)");

    private final SchemaVectorService schemaVectorService;
    private final DatasetService datasetService;
    private final MetricCatalogService metricCatalogService;

    public List<String> schemaCandidates(String question, Long datasetId, int topK) {
        if (!StringUtils.hasText(question) || datasetId == null) {
            return List.of();
        }
        Set<String> allowed = new LinkedHashSet<>();
        for (DsDatasetColumn c : datasetService.listColumns(datasetId)) {
            if (c.getColumnName() != null) {
                allowed.add(c.getColumnName());
            }
        }
        List<String> out = new ArrayList<>();
        try {
            List<Document> docs = schemaVectorService.search(question, topK, datasetId);
            for (Document doc : docs) {
                String col = extractColumn(doc.getText());
                if (col != null && allowed.contains(col)) {
                    out.add(col);
                }
            }
        } catch (Exception ignored) {
            // vector optional
        }
        return out;
    }

    public List<AnalyticsSlotFiller.MetricHint> metricCandidates(String question, int topK) {
        return metricCatalogService.searchPublishedMetricHints(question, topK);
    }

    private static String extractColumn(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = FIELD_IN_DOC.matcher(text);
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }
}