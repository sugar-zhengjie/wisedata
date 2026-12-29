package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.analytics.dto.AskPlanAttempt;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AskCompileDiagnosticService {

    private static final Pattern COL_WHITELIST =
            Pattern.compile("(?:维度|过滤)列不在白名单:\\s*(\\S+)");
    private static final Pattern MISSING_MEASURE = Pattern.compile("探索问数缺少");

    private final DatasetService datasetService;
    private final AnalyticsProperties analyticsProperties;

    public Diagnostic diagnose(AskEvidencePack pack, AskPlanAttempt.Status lastPlanStatus, String planDetail,
                               String lastValidationError, boolean legacyEnabled, boolean legacyHit) {
        List<String> primaryLines = new ArrayList<>();
        List<String> secondaryLines = new ArrayList<>();
        Category primary = Category.PLAN_FAILED;
        Category secondary = null;

        List<DsDataset> warehouse = datasetService.listWarehouseSemantic().stream()
                .filter(ds -> ds != null && datasetService.listColumnsForAnalytics(ds.getId()).stream()
                        .findAny().isPresent())
                .toList();

        if (warehouse.isEmpty()) {
            primary = Category.TABLE_NOT_FOUND;
            primaryLines.add("当前项目数仓中没有任何已登记列的语义表（请先导入 ODS/DWD 并同步元数据）。");
            return new Diagnostic(primary, primaryLines, null, List.of(), List.of());
        }

        boolean catalogHasTableMarker = pack != null && StringUtils.hasText(pack.getCatalogText())
                && pack.getCatalogText().contains("表 ");
        if (pack == null || !catalogHasTableMarker) {
            primary = Category.SCHEMA_INDEX_EMPTY;
            primaryLines.add("数仓 catalog 为空，请重建 Schema 向量索引或检查项目数据集是否入语义层。");
            return new Diagnostic(primary, primaryLines, null, List.of(), warehouseSummary(warehouse));
        }

        String colMiss = columnFromValidation(lastValidationError);
        if (colMiss != null) {
            primary = Category.COLUMN_NOT_FOUND;
            primaryLines.add("规划 DSL 引用了 catalog 中不存在的列：" + colMiss + "。");
            primaryLines.add("请在数据集中补登记该列，或让大模型改用 catalog 里的列名。");
            if (StringUtils.hasText(lastValidationError)) {
                primaryLines.add("校验：" + lastValidationError);
            }
            return build(pack, primary, primaryLines, secondary, secondaryLines);
        }

        if (lastValidationError != null && MISSING_MEASURE.matcher(lastValidationError).find()) {
            primary = Category.PLAN_FAILED;
            primaryLines.add("大模型已选表但未产出可编译的探索度量（adHocMeasures / exploreSqlOverride）。");
            primaryLines.add("校验：" + lastValidationError);
            return build(pack, primary, primaryLines, secondary, secondaryLines);
        }

        if (StringUtils.hasText(lastValidationError)) {
            primary = Category.VALIDATION_FAILED;
            primaryLines.add("问数 DSL 未通过编译校验。");
            primaryLines.add("校验：" + lastValidationError);
            return build(pack, primary, primaryLines, secondary, secondaryLines);
        }

        if (lastPlanStatus != null && lastPlanStatus != AskPlanAttempt.Status.OK) {
            primary = Category.PLAN_LLM_FAILED;
            primaryLines.add(planStatusLine(lastPlanStatus, planDetail));
        } else if (!legacyEnabled) {
            primary = Category.PLAN_FAILED;
            primaryLines.add("大模型未产出可执行的问数 DSL（规则探索链已关闭，仅依赖 LLM Plan/JOIN）。");
        } else if (!legacyHit) {
            primary = Category.PLAN_FAILED;
            primaryLines.add("大模型与规则探索均未产出可编译的问数方案。");
        } else {
            primary = Category.PLAN_FAILED;
            primaryLines.add("大模型未产出 DSL；规则探索虽有命中但未通过校验。");
        }

        if (pack.getTables() != null && pack.getTables().isEmpty()) {
            secondary = Category.PLAN_FAILED;
            secondaryLines.add("向量检索未命中与问题相关的表；catalog 中仍有 " + warehouse.size()
                    + " 张数仓表。请检查 Embedding 与 Schema 索引。");
        } else if (AskTableRecallConfidence.isLowConfidence(pack.getTables(),
                analyticsProperties.getAskTableAmbiguityMinRelativeGap())) {
            secondary = Category.AMBIGUOUS_TABLE;
            secondaryLines.add("召回 Top1/Top2 相关度接近，模型可能难以唯一选表；可在问题中写明数据集 code。");
            secondaryLines.add("召回（含 score）：" + String.join("、", recalledTablesWithScore(pack)));
        }

        return build(pack, primary, primaryLines, secondary, secondaryLines);
    }

    private static Diagnostic build(AskEvidencePack pack, Category primary, List<String> primaryLines,
                                    Category secondary, List<String> secondaryLines) {
        return new Diagnostic(primary, primaryLines, secondary, secondaryLines, recalledTables(pack));
    }

    public String formatUserMessage(Diagnostic d) {
        return formatPrimaryMessage(d) + formatSecondaryBlock(d)
                + "\n\n请根据上述原因修正配置或问题；通过后点「再检查问数」→「直接问数」。";
    }

    public String formatPrimaryMessage(Diagnostic d) {
        StringBuilder sb = new StringBuilder();
        sb.append("【").append(d.primaryCategory().userLabel()).append("】\n");
        for (String line : d.primaryLines()) {
            sb.append(line).append('\n');
        }
        if (!d.recalledTables().isEmpty() && d.secondaryCategory() != Category.AMBIGUOUS_TABLE) {
            sb.append("\n相关数仓表（节选）：").append(String.join("、", d.recalledTables()));
        }
        return sb.toString().trim();
    }

    public String formatSecondaryBlock(Diagnostic d) {
        if (d.secondaryCategory() == null || d.secondaryLines().isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("\n\n【补充·").append(d.secondaryCategory().userLabel()).append("】\n");
        for (String line : d.secondaryLines()) {
            sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private static String planStatusLine(AskPlanAttempt.Status status, String detail) {
        return switch (status) {
            case SKIPPED_DISABLED -> "问数 LLM 规划未启用（配置 wisedata.analytics.ask-plan-llm=false）。";
            case SKIPPED_POLICY -> "当前策略不允许无已发布指标时探索问数（explore-without-published-metric=false）。";
            case TIMEOUT -> "大模型规划超时"
                    + (StringUtils.hasText(detail) ? "（" + detail + "）。" : "。");
            case LLM_ERROR -> "大模型调用失败"
                    + (StringUtils.hasText(detail) ? "：" + abbreviatePlanDetail(detail) : "。");
            case JSON_EMPTY -> "大模型返回无法解析为问数 DSL"
                    + (StringUtils.hasText(detail) ? "（" + detail + "）。" : "。");
            default -> "大模型未产出有效问数方案。";
        };
    }

    private static String abbreviatePlanDetail(String detail) {
        if (detail == null) {
            return "";
        }
        String t = detail.replaceAll("\\s+", " ").trim();
        return t.length() > 240 ? t.substring(0, 239) + "…" : t;
    }

    private static String columnFromValidation(String msg) {
        if (!StringUtils.hasText(msg)) {
            return null;
        }
        Matcher m = COL_WHITELIST.matcher(msg);
        return m.find() ? m.group(1) : null;
    }

    private static List<String> recalledTables(AskEvidencePack pack) {
        if (pack == null || pack.getTables() == null || pack.getTables().isEmpty()) {
            return List.of();
        }
        return pack.getTables().stream()
                .limit(6)
                .map(t -> t.getDatasetCode() + "(id=" + t.getDatasetId() + ")")
                .collect(Collectors.toList());
    }

    private static List<String> recalledTablesWithScore(AskEvidencePack pack) {
        if (pack == null || pack.getTables() == null) {
            return List.of();
        }
        return pack.getTables().stream()
                .limit(6)
                .map(t -> t.getDatasetCode() + "(id=" + t.getDatasetId()
                        + ",score=" + (t.getRecallScore() == null ? "?" : String.format(Locale.ROOT, "%.4f",
                        t.getRecallScore())) + ")")
                .collect(Collectors.toList());
    }

    private static List<String> warehouseSummary(List<DsDataset> warehouse) {
        return warehouse.stream()
                .limit(6)
                .map(ds -> ds.getCode() + "(id=" + ds.getId() + ")")
                .toList();
    }

    public enum Category {
        SCHEMA_INDEX_EMPTY("索引 / catalog 未就绪"),
        TABLE_NOT_FOUND("未找到数仓表"),
        COLUMN_NOT_FOUND("字段未找到"),
        AMBIGUOUS_TABLE("表选择不确定"),
        PLAN_LLM_FAILED("大模型规划失败"),
        VALIDATION_FAILED("DSL 校验失败"),
        PLAN_FAILED("未能生成问数方案");

        private final String userLabel;

        Category(String userLabel) {
            this.userLabel = userLabel;
        }

        public String userLabel() {
            return userLabel;
        }

        public String flywheelStage() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record Diagnostic(
            Category primaryCategory,
            List<String> primaryLines,
            Category secondaryCategory,
            List<String> secondaryLines,
            List<String> recalledTables) {
    }
}