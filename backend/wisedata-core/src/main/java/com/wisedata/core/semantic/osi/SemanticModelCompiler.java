package com.wisedata.core.semantic.osi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.MetricExpressionKind;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.config.SemanticProperties;
import com.wisedata.core.entity.SemDerivedDataset;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemDerivedDatasetMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class SemanticModelCompiler {

    private static final Pattern METRIC_REF = Pattern.compile("\\{\\{\\s*metric:([a-zA-Z0-9_.-]+)\\s*\\}\\}");

    private final SemMetricMapper metricMapper;
    private final SemDerivedDatasetMapper derivedDatasetMapper;
    private final SemanticProperties semanticProperties;
    private final ObjectMapper objectMapper;

    public boolean useDefinedMaterialization(AnalyticsQuery query) {
        if (query != null && StringUtils.hasText(query.getMaterializationMode())) {
            return "DEFINED".equalsIgnoreCase(query.getMaterializationMode());
        }
        return "DEFINED".equalsIgnoreCase(semanticProperties.getQueryDefaultMaterialization());
    }

    public Long resolveDatasetId(SemMetric surface, SemMetric physical, Long bindingDatasetId) {
        if (useTableMaterialization(null) && surface.getDerivedDatasetId() != null) {
            SemDerivedDataset derived = derivedDatasetMapper.selectById(surface.getDerivedDatasetId());
            if (derived != null && derived.getMaterializedDatasetId() != null) {
                return derived.getMaterializedDatasetId();
            }
        }
        if (bindingDatasetId != null) {
            return bindingDatasetId;
        }
        return physical.getSourceDatasetId();
    }

    public boolean useTableMaterialization(AnalyticsQuery query) {
        return !useDefinedMaterialization(query);
    }

    public String resolveFormula(SemMetric surface, SemMetric physical, String bindingColumn, String dialect) {
        MetricExpressionKind kind = MetricExpressionKind.from(surface.getExpressionKind());
        if (kind == MetricExpressionKind.COLUMN) {
            if (StringUtils.hasText(bindingColumn)) {
                return bindingColumn;
            }
            throw new BizException("COLUMN 指标缺少绑定列");
        }
        if (kind == MetricExpressionKind.COMPOSE) {
            return expandCompose(surface);
        }
        if (kind == MetricExpressionKind.WINDOW) {
            return expandWindow(surface, physical, dialect);
        }
        if (StringUtils.hasText(physical.getFormula())) {
            return physical.getFormula();
        }
        if (StringUtils.hasText(bindingColumn)) {
            return "SUM(" + bindingColumn + ")";
        }
        return physical.getFormula();
    }

    public List<String> metricDependencyCodes(SemMetric surface) {
        List<String> codes = new ArrayList<>();
        MetricExpressionKind kind = MetricExpressionKind.from(surface.getExpressionKind());
        if (kind == MetricExpressionKind.WINDOW) {
            String base = readJson(surface.getExpressionJson(), "baseMetricCode");
            if (StringUtils.hasText(base)) {
                codes.add(base);
            }
        }
        if (kind == MetricExpressionKind.COMPOSE) {
            String expr = readJson(surface.getExpressionJson(), "expr");
            if (StringUtils.hasText(expr)) {
                Matcher m = METRIC_REF.matcher(expr);
                while (m.find()) {
                    codes.add(m.group(1));
                }
            }
        }
        return codes;
    }

    public String definedLayerSql(SemDerivedDataset derived, String dialect, String quotedTable) {
        if (derived == null || !StringUtils.hasText(derived.getDefinitionJson())) {
            return "SELECT * FROM " + quotedTable;
        }
        return "/* osi-defined */ SELECT * FROM " + quotedTable;
    }

    private String expandCompose(SemMetric surface) {
        String expr = readJson(surface.getExpressionJson(), "expr");
        if (!StringUtils.hasText(expr)) {
            throw new BizException("COMPOSE 指标缺少 expr");
        }
        Matcher m = METRIC_REF.matcher(expr);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String code = m.group(1);
            SemMetric ref = findPublishedMetric(code);
            String replacement = ref.getFormula() != null ? ref.getFormula() : code;
            m.appendReplacement(sb, Matcher.quoteReplacement("(" + replacement + ")"));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private String expandWindow(SemMetric surface, SemMetric physical, String dialect) {
        String baseCode = readJson(surface.getExpressionJson(), "baseMetricCode");
        String function = readJson(surface.getExpressionJson(), "function");
        if (!StringUtils.hasText(function)) {
            function = "avg";
        }
        int periods = readJsonInt(surface.getExpressionJson(), "periods", 7);
        SemMetric base = findPublishedMetric(baseCode);
        String inner = base.getFormula() != null ? base.getFormula() : "SUM(1)";
        String fn = function.trim().toUpperCase(Locale.ROOT);
        return fn + "( " + inner + " ) OVER (ORDER BY metric_time ROWS " + periods + " PRECEDING)";
    }

    private SemMetric findPublishedMetric(String code) {
        if (!StringUtils.hasText(code)) {
            throw new BizException("指标引用为空");
        }
        SemMetric ref = metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemMetric::getCode, code)
                .eq(SemMetric::getStatus, SemanticStatus.PUBLISHED.name())
                .last("LIMIT 1"));
        if (ref == null) {
            throw new BizException("引用指标未发布: " + code);
        }
        return ref;
    }

    private String readJson(String json, String field) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            return node.path(field).asText(null);
        } catch (Exception ex) {
            return null;
        }
    }

    private int readJsonInt(String json, String field, int defaultValue) {
        if (!StringUtils.hasText(json)) {
            return defaultValue;
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            return node.path(field).asInt(defaultValue);
        } catch (Exception ex) {
            return defaultValue;
        }
    }
}