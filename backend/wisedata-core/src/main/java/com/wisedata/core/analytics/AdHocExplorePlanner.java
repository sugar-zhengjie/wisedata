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

    private static final Map<String, List<String>> DIM_SYNONYMS = Map.of(
            "治疗臂", List.of("treatment_arm", "arm", "trt_arm"),
            "国家", List.of("country", "country_code", "nation"),
            "中心", List.of("site_id", "site", "center"),
            "性别", List.of("sex", "gender"),
            "MedDRA SOC", List.of("ae_soc", "soc"),
            "meddra soc", List.of("ae_soc", "soc"));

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
        for (String dimLabel : parsed.dimensions()) {
            String col = resolveDimensionColumn(dimLabel, columns, publishedDims, ds.getId());
            if (col == null || !names.contains(col)) {
                return Optional.empty();
            }
            dimCols.add(col);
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
            if (!measureColumnsPresent(m.kind(), names, subjectCol)) {
                return Optional.empty();
            }
        }
        int score = parsed.measures().size() * 5 + parsed.dimensions().size() * 5 + layerBonus(ds) + nameBonus(ds);
        return Optional.of(new DatasetPick(ds, dialect, dimCols, filters, subjectCol, parsed.measures(), score));
    }

    private static int nameBonus(DsDataset ds) {
        String blob = ((ds.getCode() == null ? "" : ds.getCode()) + " " + (ds.getName() == null ? "" : ds.getName()))
                .toLowerCase(Locale.ROOT);
        if (blob.contains("adverse") || blob.contains("ae_raw")) {
            return 20;
        }
        if (blob.contains("demographic") || blob.contains("demog")) {
            return 12;
        }
        if (blob.contains("subject") || blob.contains("patient")) {
            return 6;
        }
        return 0;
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

    private static boolean measureColumnsPresent(NaturalLanguageAskParser.MeasureKind kind, Set<String> names,
                                                 String subjectCol) {
        return switch (kind) {
            case COUNT_DISTINCT_SUBJECT -> subjectCol != null;
            case AVG_AGE -> names.contains("age");
            case AVG_BMI -> names.contains("bmi");
            case BIOMARKER_POSITIVE_SHARE -> subjectCol != null && names.contains("biomarker_status");
            case COUNT_EVENT_ROWS -> names.contains("ae_soc") || names.contains("ae_term") || names.contains("patient_id");
            case EVENT_FLAG_SHARE -> false;
            case OTHER -> false;
        };
    }

    private String resolveFilterColumn(NaturalLanguageAskParser.ParsedFilter pf, List<DsDatasetColumn> columns) {
        if ("rand_date".equalsIgnoreCase(pf.columnHint()) || pf.columnHint().contains("rand")) {
            return firstPresent(columnNames(columns), List.of("rand_date", "randomization_date", "rnd_date"));
        }
        if ("treatment_arm".equalsIgnoreCase(pf.columnHint())) {
            return firstPresent(columnNames(columns), List.of("treatment_arm", "arm", "trt_arm"));
        }
        return resolveDimensionColumn(pf.columnHint(), columns, List.of(), null);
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
                                          List<SemDimension> publishedDims, Long datasetId) {
        if (!StringUtils.hasText(label)) {
            return null;
        }
        String norm = label.trim();
        if (norm.toUpperCase(Locale.ROOT).contains("SOC") || norm.toUpperCase(Locale.ROOT).contains("MEDDRA")) {
            String hit = firstPresent(columnNames(columns), List.of("ae_soc", "soc", "meddra_soc"));
            if (hit != null) {
                return hit;
            }
        }
        if (norm.toUpperCase(Locale.ROOT).contains("ECOG")) {
            String hit = firstPresent(columnNames(columns), List.of("ecog", "ecog_ps", "ecog_baseline"));
            if (hit != null) {
                return hit;
            }
        }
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
        List<String> synonyms = DIM_SYNONYMS.get(norm);
        if (synonyms != null) {
            String hit = firstPresent(columnNames(columns), synonyms);
            if (hit != null) {
                return hit;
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
        String snake = norm.replaceAll("\\s+", "_").toLowerCase(Locale.ROOT);
        if (columnNames(columns).contains(snake)) {
            return snake;
        }
        return null;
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
                               List<NaturalLanguageAskParser.ParsedMeasure> measureSpecs, int score) {

        List<AdHocMeasure> measures(String dialect, List<SemMetric> published, SemBindingMapper bindingMapper) {
            List<AdHocMeasure> out = new ArrayList<>();
            for (NaturalLanguageAskParser.ParsedMeasure spec : measureSpecs) {
                String sql = PublishedMeasureMatcher.match(spec, published, dataset.getId(), bindingMapper)
                        .map(PublishedMeasureMatcher::formulaOrNull)
                        .orElse(null);
                if (sql == null) {
                    sql = expr(dialect, spec.kind());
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
                String sql = i < compiled.size() ? compiled.get(i).getSqlExpr() : expr(dialect, spec.kind());
                measures.add(new ExplorePlan.MeasureSeed(spec, sql, bindingColumnFor(spec.kind())));
            }
            return new ExplorePlan.CatalogSeed(dataset.getId(), question, dims, measures, filters);
        }

        Map<String, String> dimensionGroupExprs(NaturalLanguageAskParser.ParsedAsk parsed, String dialect) {
            Map<String, String> out = new LinkedHashMap<>();
            List<String> labels = parsed.dimensions();
            for (int i = 0; i < dimColumns.size(); i++) {
                String col = dimColumns.get(i);
                String label = i < labels.size() ? labels.get(i) : col;
                if ("ecog".equalsIgnoreCase(col) && label.toUpperCase(Locale.ROOT).contains("ECOG")) {
                    out.put(col, ecogStratumExpr(dialect, col));
                }
            }
            return out;
        }

        private String bindingColumnFor(NaturalLanguageAskParser.MeasureKind kind) {
            return switch (kind) {
                case COUNT_DISTINCT_SUBJECT -> subjectCol;
                case AVG_AGE -> "age";
                case AVG_BMI -> "bmi";
                case BIOMARKER_POSITIVE_SHARE -> "biomarker_status";
                case COUNT_EVENT_ROWS -> null;
                case EVENT_FLAG_SHARE -> null;
                case OTHER -> null;
            };
        }

        private String expr(String dialect, NaturalLanguageAskParser.MeasureKind kind) {
            return switch (kind) {
                case COUNT_DISTINCT_SUBJECT -> "COUNT(DISTINCT "
                        + AnalyticsSqlCompiler.quote(dialect, subjectCol) + ")";
                case AVG_AGE -> "AVG(" + AnalyticsSqlCompiler.quote(dialect, "age") + ")";
                case AVG_BMI -> "AVG(" + AnalyticsSqlCompiler.quote(dialect, "bmi") + ")";
                case BIOMARKER_POSITIVE_SHARE -> biomarkerPositiveShareExpr(dialect, subjectCol);
                case COUNT_EVENT_ROWS -> "COUNT(*)";
                case EVENT_FLAG_SHARE -> null;
                case OTHER -> null;
            };
        }
    }

    private static String ecogStratumExpr(String dialect, String ecogColumn) {
        String q = AnalyticsSqlCompiler.quote(dialect, ecogColumn);
        return "CASE WHEN " + AnalyticsSqlCompiler.castAsInteger(dialect, q) + " <= 1"
                + " THEN 'ECOG 0-1' ELSE 'ECOG >=2' END";
    }

    private static String biomarkerPositiveShareExpr(String dialect, String subjectCol) {
        String subj = AnalyticsSqlCompiler.quote(dialect, subjectCol);
        String biom = AnalyticsSqlCompiler.quote(dialect, "biomarker_status");
        return "100.0 * COUNT(DISTINCT CASE WHEN " + biom + " = 'Positive' THEN " + subj + " END)"
                + " / NULLIF(COUNT(DISTINCT " + subj + "), 0)";
    }
}