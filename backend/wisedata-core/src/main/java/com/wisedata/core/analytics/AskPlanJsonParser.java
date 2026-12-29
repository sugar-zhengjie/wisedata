package com.wisedata.core.analytics;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.core.analytics.dto.AdHocMeasure;
import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AskPlanJsonParser {

    private final ObjectMapper objectMapper;
    private final DatasetService datasetService;

    public Optional<AnalyticsQuery> parse(String raw, String question, AnalyticsQuery previous) {
        if (!StringUtils.hasText(raw)) {
            return Optional.empty();
        }
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return Optional.empty();
        }
        try {
            JsonNode root = objectMapper.readTree(raw.substring(start, end + 1));
            if (root.hasNonNull("error")) {
                AskExploreTraceLog.llmFailed("plan-declined", root.get("error").asText());
                return Optional.empty();
            }
            AnalyticsQuery query = previous != null ? previous.copy() : new AnalyticsQuery();
            query.setQuestion(question);
            if (root.hasNonNull("metricCode")) {
                String code = root.get("metricCode").asText();
                if (StringUtils.hasText(code)) {
                    query.setMetricCode(code);
                    query.setExploreQuery(false);
                }
            }
            if (root.hasNonNull("datasetId")) {
                long datasetId = root.get("datasetId").asLong();
                DsDataset ds = datasetService.getById(datasetId);
                if (ds == null) {
                    AskExploreTraceLog.llmFailed("plan-validate", "datasetId not found: " + datasetId);
                    return Optional.empty();
                }
                query.setDatasetId(datasetId);
            }
            if (root.hasNonNull("exploreQuery")) {
                query.setExploreQuery(root.get("exploreQuery").asBoolean(true));
            } else if (query.getMetricCode() == null) {
                query.setExploreQuery(true);
            }
            if (root.hasNonNull("chartType")) {
                boolean multiMeasure = root.has("adHocMeasures") && root.get("adHocMeasures").isArray()
                        && root.get("adHocMeasures").size() > 1;
                query.setChartType(ChartTypeCatalog.normalize(root.get("chartType").asText("bar"), multiMeasure));
            }
            if (root.hasNonNull("limit")) {
                query.setLimit(root.get("limit").asInt(200));
            } else if (query.getLimit() == null) {
                query.setLimit(200);
            }
            if (root.has("dimensions") && root.get("dimensions").isArray()) {
                List<String> dims = new ArrayList<>();
                for (JsonNode n : root.get("dimensions")) {
                    dims.add(n.asText());
                }
                query.setDimensions(dims);
            }
            if (root.has("filters") && root.get("filters").isArray()) {
                List<AnalyticsFilter> filters = new ArrayList<>();
                for (JsonNode n : root.get("filters")) {
                    AnalyticsFilter f = new AnalyticsFilter();
                    f.setColumn(n.path("column").asText());
                    f.setOp(n.path("op").asText("eq"));
                    if (n.has("value")) {
                        f.setValue(n.get("value").asText());
                    }
                    filters.add(f);
                }
                query.setFilters(filters);
            }
            if (root.hasNonNull("exploreSqlOverride")) {
                String sql = AnalyticsSqlCompiler.assertExploreOverrideSql(root.get("exploreSqlOverride").asText());
                if (query.getDatasetId() != null) {
                    DsDataset bound = datasetService.getById(query.getDatasetId());
                    if (bound != null) {
                        sql = ExploreSqlPrimaryTableBinder.bindPrimaryTable(
                                sql, datasetService.resolveWarehouseTable(bound));
                    }
                }
                query.setExploreSqlOverride(sql);
            }
            parseMeasures(root, query);
            if (root.hasNonNull("metricName")) {
                query.setMetricName(root.get("metricName").asText());
            }
            if (query.getMetricCode() == null && query.getAdHocMeasures() != null && !query.getAdHocMeasures().isEmpty()) {
                AdHocMeasure m = query.getAdHocMeasures().get(0);
                query.setMetricCode(m.getAlias());
                if (query.getMetricName() == null) {
                    query.setMetricName(m.getLabel());
                }
            }
            return Optional.of(query);
        } catch (Exception e) {
            AskExploreTraceLog.llmFailed("plan-parse", e.getMessage());
            log.warn("ask plan json rejected: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private static void parseMeasures(JsonNode root, AnalyticsQuery query) {
        if (!root.has("adHocMeasures") || !root.get("adHocMeasures").isArray()) {
            if (root.hasNonNull("metricAlias")) {
                AdHocMeasure m = new AdHocMeasure();
                m.setAlias(root.path("metricAlias").asText("ask_metric"));
                m.setLabel(root.path("metricLabel").asText("问数指标"));
                m.setSqlExpr(m.getLabel());
                query.setAdHocMeasures(List.of(m));
            }
            return;
        }
        List<AdHocMeasure> measures = new ArrayList<>();
        Iterator<JsonNode> it = root.get("adHocMeasures").elements();
        while (it.hasNext()) {
            JsonNode n = it.next();
            AdHocMeasure m = new AdHocMeasure();
            m.setAlias(n.path("alias").asText("m"));
            m.setLabel(n.path("label").asText(m.getAlias()));
            m.setSqlExpr(n.path("sqlExpr").asText(m.getLabel()));
            measures.add(m);
        }
        query.setAdHocMeasures(measures);
    }
}