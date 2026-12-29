package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AdHocMeasure;
import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.ExplorePlan;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.warehouse.WarehouseDatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemDimension;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.semantic.SemanticService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 无已发布指标时，从自然语言 + 数仓列定义推断 GROUP BY 聚合查询（探索问数）。
 */
@Service
@RequiredArgsConstructor
public class AdHocExplorePlanner {

    private static final List<String> GROUP_COLUMN_FALLBACK =
            List.of("arm", "group", "category", "class", "type", "segment", "cohort", "region", "country");

    private static final List<String> SUBJECT_COLUMNS =
            List.of("patient_id", "subject_id", "usubjid", "subjid");

    private final AnalyticsProperties analyticsProperties;
    private final DatasetService datasetService;
    private final WarehouseDatasetService warehouseDatasetService;
    private final SemanticService semanticService;
    private final SemBindingMapper bindingMapper;

    public Optional<ExplorePlan> tryPlan(String question, AnalyticsQuery previous) {
        if (!analyticsProperties.isExploreWithoutPublishedMetric()) {
            return Optional.empty();
        }
        NaturalLanguageAskParser.ParsedAsk parsed = NaturalLanguageAskParser.parse(question);
        if (!NaturalLanguageAskParser.looksLikeMultiMeasureAggregate(parsed)) {
            return Optional.empty();
        }
        DatasetPick pick = pickDataset(parsed);
        if (pick == null) {
            return Optional.empty();
        }
        List<SemMetric> published = semanticService.listPublishedMetrics();
        String dialect = pick.dialect();
        List<AdHocMeasure> adHocMeasures = pick.measures(dialect, published, bindingMapper);
        if (adHocMeasures.isEmpty()) {
            return Optional.empty();
        }
        AnalyticsQuery query = previous != null ? previous.copy() : new AnalyticsQuery();
        query.setQuestion(question);
        query.setExploreQuery(true);
        query.setDatasetId(pick.dataset().getId());
        query.setDimensions(pick.dimColumns());
        query.setChartType("table");
        if (question != null) {
            String q = question.toLowerCase(Locale.ROOT);
            if (q.contains("top 10") || q.contains("top10")) {
                query.setLimit(10);
            }
        }
        query.setLimit(query.getLimit() == null ? 200 : query.getLimit());
        query.setFilters(pick.filters());
        query.setAdHocMeasures(adHocMeasures);
        query.setMetricCode(adHocMeasures.getFirst().getAlias());
        query.setMetricName("问数");
        query.setDimensionGroupExprs(pick.dimensionGroupExprs(parsed, dialect));
        ExplorePlan.CatalogSeed catalog = pick.catalogSeed(question, parsed, adHocMeasures);
        return Optional.of(new ExplorePlan(query, catalog));
    }

    private DatasetPick pickDataset(NaturalLanguageAskParser.ParsedAsk parsed) {
        List<SemDimension> publishedDims = semanticService.listDimensions(null);
        String dialect = warehouseDatasetService.warehouse().getDialect();
        var warehouse = datasetService.listWarehouseSemantic();
        DatasetPick best = null;
        int bestScore = 0;
        for (DsDataset ds : warehouse) {
            List<DsDatasetColumn> columns = datasetService.listColumnsForAnalytics(ds.getId());
            if (columns.isEmpty()) {
                continue;
            }
            Optional<DatasetPick> candidate = tryDataset(ds, dialect, columns, parsed, publishedDims);
            if (candidate.isEmpty()) {
                continue;
            }
            int score = candidate.get().score();
            if (score > bestScore) {
                bestScore = score;
                best = candidate.get();
            }
        }
        return best;
    }

    private Optional<DatasetPick> tryDataset(DsDataset ds, String dialect, List<DsDatasetColumn> columns,
                                               NaturalLanguageAskParser.ParsedAsk parsed,
                                               List<SemDimension> publishedDims) {
        Set<String> names = columns.stream()
                .map(DsDatasetColumn::getColumnName)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());
        String subjectCol = firstPresent(names, SUBJECT_COLUMNS);
        List<String> dimCols = new ArrayList<>();
        Set<String> usedDimCols = new java.util.LinkedHashSet<>();
        for (String dimLabel : parsed.dimensions()) {
            String col = resolveDimensionColumn(dimLabel, columns, publishedDims, ds.getId(), usedDimCols);
            if (col == null || !names.contains(col)) {
                return Optional.empty();
            }
            dimCols.add(col);
            usedDimCols.add(col);
        }
        List<AnalyticsFilter> filters = new ArrayList<>();
        for (NaturalLanguageAskParser.ParsedFilter pf : parsed.filters()) {
            String col = resolveFilterColumn(pf, columns);
            if (col == null || !names.contains(col)) {
                return Optional.empty();
            }
            AnalyticsFilter f = new AnalyticsFilter();
            f.setColumn(col);
            f.setOp(pf.op());
            f.setValue(pf.valueHint());
            filters.add(f);
        }
        for (NaturalLanguageAskParser.ParsedMeasure m : parsed.measures()) {
            if (!measureColumnsPresent(m, columns, subjectCol)) {
                return Optional.empty();
            }
        }
        int score = parsed.measures().size() * 5 + parsed.dimensions().size() * 5 + layerBonus(ds);
        return Optional.of(
                new DatasetPick(ds, dialect, dimCols, filters, subjectCol, parsed.measures(), columns, score));
    }

    private static int layerBonus(DsDataset ds) {
        String layer = ds.getLayer() == null ? "" : ds.getLayer().toUpperCase(Locale.ROOT);
        return switch (layer) {
            case "DWS", "ADS" -> 8;
            case "DWD" -> 5;
            case "DIM" -> 4;
            default -> 0;
        };
    }

    private static boolean measureColumnsPresent(NaturalLanguageAskParser.ParsedMeasure measure,
                                                 List<DsDatasetColumn> columns, String subjectCol) {
        Set<String> names = columnNameSet(columns);
        return switch (measure.kind()) {
            case COUNT_DISTINCT -> subjectCol != null;
            case AVG -> resolveMeasureValueColumn(measure.label(), names) != null;
            case COUNT_ROWS -> true;
            case RATIO -> subjectCol != null && resolveRatioFlagColumn(measure, columns) != null;
            case OTHER -> false;
        };
    }

    private static Set<String> columnNameSet(List<DsDatasetColumn> columns) {
        return columns.stream()
                .map(DsDatasetColumn::getColumnName)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());
    }

    private static String resolveMeasureValueColumn(String measureLabel, Set<String> names) {
        if (!StringUtils.hasText(measureLabel)) {
            return null;
        }
        String hint = measureLabel.replaceFirst("^平均\\s*", "").trim();
        String snake = hint.replaceAll("[^a-zA-Z0-9]+", "_").toLowerCase(Locale.ROOT).replaceAll("^_|_$", "");
        if (StringUtils.hasText(snake) && names.contains(snake)) {
            return snake;
        }
        return matchColumnByLabelTokens(hint, new ArrayList<>(names), Set.of());
    }

    private static String resolveRatioFlagColumn(NaturalLanguageAskParser.ParsedMeasure measure,
                                                 List<DsDatasetColumn> columns) {
        Set<String> names = columnNameSet(columns);
        if (StringUtils.hasText(measure.flagColumn()) && names.contains(measure.flagColumn())) {
            return measure.flagColumn();
        }
        String fromLabel = matchColumnByLabelTokens(
                measure.label() == null ? "" : measure.label(), new ArrayList<>(names), Set.of());
        if (fromLabel != null) {
            return fromLabel;
        }
        return null;
    }

    private String resolveFilterColumn(NaturalLanguageAskParser.ParsedFilter pf, List<DsDatasetColumn> columns) {
        return resolveDimensionColumn(pf.columnHint(), columns, List.of(), null, Set.of());
    }

    private static List<String> columnNames(List<DsDatasetColumn> columns) {
        return columns.stream().map(DsDatasetColumn::getColumnName).filter(StringUtils::hasText).toList();
    }

    private static String firstPresent(Set<String> names, List<String> candidates) {
        for (String c : candidates) {
            if (names.contains(c)) {
                return c;
            }
        }
        return null;
    }

    private static String firstPresent(List<String> names, List<String> candidates) {
        for (String c : candidates) {
            if (names.contains(c)) {
                return c;
            }
        }
        return null;
    }

    private String resolveDimensionColumn(String label, List<DsDatasetColumn> columns,
                                          List<SemDimension> publishedDims, Long datasetId,
                                          Set<String> alreadyUsed) {
        if (!StringUtils.hasText(label)) {
            return null;
        }
        String norm = label.trim();
        for (SemDimension dim : publishedDims) {
            if (dim.getName() != null && (dim.getName().contains(norm) || norm.contains(dim.getName()))) {
                String bound = bindingColumn(dim.getId(), datasetId);
                if (bound != null) {
                    return bound;
                }
            }
            if (dim.getCode() != null && norm.equalsIgnoreCase(dim.getCode())) {
                String bound = bindingColumn(dim.getId(), datasetId);
                if (bound != null) {
                    return bound;
                }
            }
        }
        for (DsDatasetColumn col : columns) {
            if (norm.equalsIgnoreCase(col.getColumnName())) {
                return col.getColumnName();
            }
            if (col.getColumnAlias() != null && col.getColumnAlias().contains(norm)) {
                return col.getColumnName();
            }
            if (col.getColumnComment() != null && col.getColumnComment().contains(norm)) {
                return col.getColumnName();
            }
        }
        String snake = norm.replaceAll("[^a-zA-Z0-9]+", "_").toLowerCase(Locale.ROOT).replaceAll("^_|_$", "");
        if (StringUtils.hasText(snake) && columnNames(columns).contains(snake)) {
            return snake;
        }
        String tokenHit = matchColumnByLabelTokens(norm, columnNames(columns), alreadyUsed);
        if (tokenHit != null) {
            return tokenHit;
        }
        return fallbackGroupColumn(columnNames(columns), alreadyUsed);
    }

    private static String matchColumnByLabelTokens(String label, List<String> columnNames, Set<String> alreadyUsed) {
        String[] tokens = label.toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        String best = null;
        int bestScore = 0;
        for (String col : columnNames) {
            if (alreadyUsed.contains(col)) {
                continue;
            }
            String c = col.toLowerCase(Locale.ROOT);
            int score = 0;
            for (String tok : tokens) {
                if (tok.length() >= 2 && c.contains(tok)) {
                    score++;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = col;
            }
        }
        return bestScore > 0 ? best : null;
    }

    private static String fallbackGroupColumn(List<String> columnNames, Set<String> alreadyUsed) {
        List<String> hits = GROUP_COLUMN_FALLBACK.stream()
                .filter(columnNames::contains)
                .filter(c -> !alreadyUsed.contains(c))
                .toList();
        return hits.size() == 1 ? hits.getFirst() : null;
    }

    private String bindingColumn(Long dimensionId, Long datasetId) {
        SemBinding binding = bindingMapper.selectOne(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "DIMENSION")
                .eq(SemBinding::getLogicalId, dimensionId)
                .eq(datasetId != null, SemBinding::getDatasetId, datasetId)
                .orderByDesc(SemBinding::getId)
                .last("LIMIT 1"));
        return binding == null ? null : binding.getColumnName();
    }

    private record DatasetPick(DsDataset dataset, String dialect, List<String> dimColumns,
                               List<AnalyticsFilter> filters, String subjectCol,
                               List<NaturalLanguageAskParser.ParsedMeasure> measureSpecs, List<DsDatasetColumn> columns,
                               int score) {

        Set<String> columnNames() {
            return columnNameSet(columns);
        }

        List<AdHocMeasure> measures(String dialect, List<SemMetric> published, SemBindingMapper bindingMapper) {
            List<AdHocMeasure> out = new ArrayList<>();
            for (NaturalLanguageAskParser.ParsedMeasure spec : measureSpecs) {
                String sql = PublishedMeasureMatcher.match(spec, published, dataset.getId(), bindingMapper)
                        .map(PublishedMeasureMatcher::formulaOrNull)
                        .orElse(null);
                if (sql == null) {
                    sql = expr(dialect, spec);
                }
                if (sql == null) {
                    continue;
                }
                AdHocMeasure m = new AdHocMeasure();
                m.setLabel(spec.label());
                m.setAlias(spec.key());
                m.setSqlExpr(sql);
                out.add(m);
            }
            return out;
        }

        ExplorePlan.CatalogSeed catalogSeed(String question, NaturalLanguageAskParser.ParsedAsk parsed,
                                            List<AdHocMeasure> compiled) {
            List<ExplorePlan.DimSeed> dims = new ArrayList<>();
            List<String> labels = parsed.dimensions();
            for (int i = 0; i < dimColumns.size(); i++) {
                String label = i < labels.size() ? labels.get(i) : dimColumns.get(i);
                dims.add(new ExplorePlan.DimSeed(label, dimColumns.get(i)));
            }
            List<ExplorePlan.MeasureSeed> measures = new ArrayList<>();
            for (int i = 0; i < measureSpecs.size(); i++) {
                NaturalLanguageAskParser.ParsedMeasure spec = measureSpecs.get(i);
                String sql = i < compiled.size() ? compiled.get(i).getSqlExpr() : expr(dialect, spec);
                measures.add(new ExplorePlan.MeasureSeed(spec, sql, bindingColumnFor(spec)));
            }
            return new ExplorePlan.CatalogSeed(dataset.getId(), question, dims, measures, filters);
        }

        Map<String, String> dimensionGroupExprs(NaturalLanguageAskParser.ParsedAsk parsed, String dialect) {
            return Map.of();
        }

        private String bindingColumnFor(NaturalLanguageAskParser.ParsedMeasure spec) {
            return switch (spec.kind()) {
                case COUNT_DISTINCT -> subjectCol;
                case AVG -> resolveMeasureValueColumn(spec.label(), columnNames());
                case RATIO -> resolveRatioFlagColumn(spec, columns);
                case COUNT_ROWS -> null;
                case OTHER -> null;
            };
        }

        private String expr(String dialect, NaturalLanguageAskParser.ParsedMeasure spec) {
            return switch (spec.kind()) {
                case COUNT_DISTINCT -> "COUNT(DISTINCT "
                        + AnalyticsSqlCompiler.quote(dialect, subjectCol) + ")";
                case AVG -> {
                    String col = resolveMeasureValueColumn(spec.label(), columnNames());
                    yield col == null ? null : "AVG(" + AnalyticsSqlCompiler.quote(dialect, col) + ")";
                }
                case RATIO -> ratioShareExpr(dialect, subjectCol, spec, columns);
                case COUNT_ROWS -> "COUNT(*)";
                case OTHER -> null;
            };
        }
    }

    private static String ratioShareExpr(String dialect, String subjectCol,
                                         NaturalLanguageAskParser.ParsedMeasure spec, List<DsDatasetColumn> columns) {
        String flagCol = resolveRatioFlagColumn(spec, columns);
        if (flagCol == null || subjectCol == null) {
            return null;
        }
        String flagVal = StringUtils.hasText(spec.flagValue()) ? spec.flagValue() : "1";
        String subj = AnalyticsSqlCompiler.quote(dialect, subjectCol);
        String flag = AnalyticsSqlCompiler.quote(dialect, flagCol);
        String match = flag + " = " + formatFlagLiteral(flagVal);
        return "100.0 * COUNT(DISTINCT CASE WHEN " + match + " THEN " + subj + " END)"
                + " / NULLIF(COUNT(DISTINCT " + subj + "), 0)";
    }

    private static String formatFlagLiteral(String value) {
        if (value == null) {
            return "1";
        }
        String v = value.trim();
        if (v.matches("-?\\d+(\\.\\d+)?")) {
            return v;
        }
        return "'" + v.replace("'", "''") + "'";
    }

}