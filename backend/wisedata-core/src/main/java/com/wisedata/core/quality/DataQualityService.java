package com.wisedata.core.quality;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.entity.DqAnomalyProfile;
import com.wisedata.core.entity.DqProfileRun;
import com.wisedata.core.entity.DqRule;
import com.wisedata.core.entity.DqRuleRun;
import com.wisedata.core.mapper.DqAnomalyProfileMapper;
import com.wisedata.core.mapper.DqProfileRunMapper;
import com.wisedata.core.mapper.DqRuleMapper;
import com.wisedata.core.mapper.DqRuleRunMapper;
import com.wisedata.core.quality.dto.DqRuleSpec;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class DataQualityService {

    private final DqRuleMapper ruleMapper;
    private final DqRuleRunMapper ruleRunMapper;
    private final DqAnomalyProfileMapper anomalyProfileMapper;
    private final DqProfileRunMapper profileRunMapper;
    private final DqYamlRuleParser yamlRuleParser;
    private final DqAlertDispatcher alertDispatcher;
    private final DatasetService datasetService;
    private final ObjectMapper objectMapper;
    private final QualityMonitorService qualityMonitorService;

    public List<DqRule> listRules() {
        List<Long> datasetIds = datasetService.list().stream()
                .map(d -> d.getId())
                .filter(Objects::nonNull)
                .toList();
        if (datasetIds.isEmpty()) {
            return List.of();
        }
        return ruleMapper.selectList(new LambdaQueryWrapper<DqRule>()
                .in(DqRule::getDatasetId, datasetIds)
                .orderByDesc(DqRule::getId));
    }

    public PageResult<DqRule> pageRules(PageQuery query) {
        List<Long> datasetIds = datasetService.list().stream()
                .map(d -> d.getId())
                .filter(Objects::nonNull)
                .toList();
        if (datasetIds.isEmpty()) {
            return PageResult.of(0, query.page(), query.size(), List.of());
        }
        return MapperPage.select(ruleMapper, new LambdaQueryWrapper<DqRule>()
                .in(DqRule::getDatasetId, datasetIds)
                .orderByDesc(DqRule::getId), query);
    }

    public DqRule saveRule(DqRule rule) {
        if (rule.getDatasetId() != null) {
            datasetService.getById(rule.getDatasetId());
        }
        rule.setUpdatedAt(LocalDateTime.now());
        if (rule.getId() == null) {
            rule.setCreatedAt(LocalDateTime.now());
            ruleMapper.insert(rule);
        } else {
            ruleMapper.updateById(rule);
        }
        return rule;
    }

    public DqRuleRun executeRule(Long ruleId) {
        DqRule rule = ruleMapper.selectById(ruleId);
        if (rule == null) {
            throw new BizException("rule not found");
        }
        if (rule.getDatasetId() != null) {
            datasetService.getById(rule.getDatasetId());
        }
        List<DqRuleSpec> specs = yamlRuleParser.parse(rule.getYamlBody());
        if (specs.isEmpty()) {
            throw new BizException("empty yaml rules");
        }
        DqRuleSpec spec = specs.getFirst();
        Long datasetId = spec.getDatasetId() != null ? spec.getDatasetId() : rule.getDatasetId();
        if (datasetId == null) {
            throw new BizException("datasetId required");
        }
        QueryResult preview = datasetService.previewDataset(datasetId, 500);
        DqRuleRun run = evaluateSpec(rule, spec, preview);
        ruleRunMapper.insert(run);
        if (!"PASS".equals(run.getStatus())) {
            alertDispatcher.dispatch(rule.getAlertChannels(), run, rule.getName());
            run.setAlertSent(true);
            ruleRunMapper.updateById(run);
        }
        return run;
    }

    public void assertEtlGate(Long flowId) {
        List<Long> datasetIds = datasetService.list().stream()
                .map(d -> d.getId())
                .filter(java.util.Objects::nonNull)
                .toList();
        if (datasetIds.isEmpty()) {
            return;
        }
        List<DqRule> rules = ruleMapper.selectList(new LambdaQueryWrapper<DqRule>()
                .eq(DqRule::getEnabled, true)
                .eq(DqRule::getEtlGate, true)
                .and(w -> w.eq(DqRule::getFlowId, flowId)
                        .or(x -> x.isNull(DqRule::getFlowId).in(DqRule::getDatasetId, datasetIds))));
        for (DqRule rule : rules) {
            DqRuleRun run = executeRule(rule.getId());
            if (!"PASS".equals(run.getStatus())) {
                run.setBlockedEtl(true);
                ruleRunMapper.updateById(run);
                throw new BizException("ETL 质量门禁阻断: " + rule.getCode() + " — " + run.getDetailJson());
            }
        }
        qualityMonitorService.assertStrongGates(flowId);
    }

    public DqAnomalyProfile enableSchemaAnomaly(Long datasetId) {
        DqAnomalyProfile p = anomalyProfileMapper.selectOne(new LambdaQueryWrapper<DqAnomalyProfile>()
                .eq(DqAnomalyProfile::getDatasetId, datasetId));
        if (p == null) {
            p = new DqAnomalyProfile();
            p.setDatasetId(datasetId);
            p.setAutoLearn(true);
            p.setEnabled(true);
            p.setSchemaHash("schema-" + datasetId);
            p.setUpdatedAt(LocalDateTime.now());
            anomalyProfileMapper.insert(p);
        } else {
            p.setEnabled(true);
            p.setUpdatedAt(LocalDateTime.now());
            anomalyProfileMapper.updateById(p);
        }
        learnBaseline(p);
        return p;
    }

    public DqProfileRun profile(Long datasetId, String mode) {
        QueryResult preview = datasetService.previewDataset(datasetId, 200);
        List<Double> nums = numericColumn(preview);
        DqProfileRun run = new DqProfileRun();
        run.setDatasetId(datasetId);
        run.setMode(mode != null ? mode.toUpperCase(Locale.ROOT) : "SNAPSHOT");
        run.setDriftMetrics("KS,PSI");
        DqAnomalyProfile profile = anomalyProfileMapper.selectOne(new LambdaQueryWrapper<DqAnomalyProfile>()
                .eq(DqAnomalyProfile::getDatasetId, datasetId));
        List<Double> baseline = loadBaseline(profile);
        if (baseline.isEmpty()) {
            baseline = nums;
        }
        run.setKs(DqDriftMath.ksStatistic(baseline, nums));
        run.setPsi(DqDriftMath.psi(baseline, nums));
        try {
            run.setDetailJson(objectMapper.writeValueAsString(Map.of(
                    "snapshot", DqDriftMath.snapshotNumericStats(nums),
                    "rowCount", preview.getRows() != null ? preview.getRows().size() : 0)));
        } catch (Exception e) {
            run.setDetailJson("{}");
        }
        run.setCreatedAt(LocalDateTime.now());
        profileRunMapper.insert(run);
        return run;
    }

    private void learnBaseline(DqAnomalyProfile p) {
        try {
            QueryResult preview = datasetService.previewDataset(p.getDatasetId(), 200);
            List<Double> nums = numericColumn(preview);
            p.setBaselineJson(objectMapper.writeValueAsString(nums));
            anomalyProfileMapper.updateById(p);
        } catch (Exception ignored) {
        }
    }

    private List<Double> loadBaseline(DqAnomalyProfile profile) {
        if (profile == null || profile.getBaselineJson() == null) {
            return List.of();
        }
        try {
            return objectMapper.readValue(profile.getBaselineJson(),
                    objectMapper.getTypeFactory().constructCollectionType(List.class, Double.class));
        } catch (Exception e) {
            return List.of();
        }
    }

    private List<Double> numericColumn(QueryResult preview) {
        if (preview.getRows() == null || preview.getRows().isEmpty()) {
            return List.of();
        }
        String col = preview.getColumns() != null && !preview.getColumns().isEmpty()
                ? preview.getColumns().getFirst().getName() : null;
        if (col == null) {
            return List.of();
        }
        List<Double> nums = new ArrayList<>();
        for (Map<String, Object> row : preview.getRows()) {
            Object v = row.get(col);
            if (v instanceof Number n) {
                nums.add(n.doubleValue());
            }
        }
        return nums;
    }

    private DqRuleRun evaluateSpec(DqRule rule, DqRuleSpec spec, QueryResult preview) {
        DqRuleRun run = new DqRuleRun();
        run.setRuleId(rule.getId());
        run.setCreatedAt(LocalDateTime.now());
        String type = spec.getType() != null ? spec.getType().toLowerCase(Locale.ROOT) : "null_rate";
        double threshold = spec.getThreshold() != null ? spec.getThreshold() : 0.05;
        run.setThreshold(threshold);
        int rows = preview.getRows() != null ? preview.getRows().size() : 0;
        if (rows == 0) {
            run.setStatus("PASS");
            run.setMetricValue(0d);
            run.setDetailJson("empty dataset");
            return run;
        }
        String col = spec.getColumn();
        if (col == null && preview.getColumns() != null && !preview.getColumns().isEmpty()) {
            col = preview.getColumns().getFirst().getName();
        }
        double metric = switch (type) {
            case "uniqueness" -> uniqueness(preview, col);
            case "null_rate" -> nullRate(preview, col);
            case "range" -> rangeViolationRate(preview, col, threshold);
            case "timeliness" -> 0;
            case "custom_sql" -> customSqlPass(spec) ? 0 : 1;
            case "volatility" -> volatilityProxy(preview, col);
            default -> nullRate(preview, col);
        };
        run.setMetricValue(metric);
        boolean pass = switch (type) {
            case "uniqueness" -> metric >= threshold;
            case "timeliness" -> true;
            case "custom_sql" -> metric == 0;
            default -> metric <= threshold;
        };
        run.setStatus(pass ? "PASS" : "FAIL");
        run.setDetailJson("type=" + type + " column=" + col + " rows=" + rows);
        return run;
    }

    private double nullRate(QueryResult preview, String col) {
        if (col == null || preview.getRows() == null) {
            return 0;
        }
        long nulls = preview.getRows().stream().filter(r -> r.get(col) == null).count();
        return (double) nulls / preview.getRows().size();
    }

    private double uniqueness(QueryResult preview, String col) {
        if (col == null || preview.getRows() == null) {
            return 1;
        }
        Set<Object> seen = new HashSet<>();
        for (Map<String, Object> row : preview.getRows()) {
            seen.add(row.get(col));
        }
        return (double) seen.size() / preview.getRows().size();
    }

    private double rangeViolationRate(QueryResult preview, String col, double max) {
        if (col == null || preview.getRows() == null) {
            return 0;
        }
        long bad = preview.getRows().stream()
                .filter(r -> r.get(col) instanceof Number n && n.doubleValue() > max)
                .count();
        return (double) bad / preview.getRows().size();
    }

    private double volatilityProxy(QueryResult preview, String col) {
        List<Double> nums = new ArrayList<>();
        if (preview.getRows() != null && col != null) {
            for (Map<String, Object> row : preview.getRows()) {
                if (row.get(col) instanceof Number n) {
                    nums.add(n.doubleValue());
                }
            }
        }
        if (nums.size() < 2) {
            return 0;
        }
        double mean = nums.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double var = nums.stream().mapToDouble(v -> Math.pow(v - mean, 2)).average().orElse(0);
        return Math.sqrt(var) / (Math.abs(mean) + 1e-6);
    }

    private boolean customSqlPass(DqRuleSpec spec) {
        return spec.getSql() == null || !spec.getSql().toLowerCase(Locale.ROOT).contains("drop ");
    }
}