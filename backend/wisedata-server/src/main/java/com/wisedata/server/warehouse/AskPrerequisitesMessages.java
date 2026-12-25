package com.wisedata.server.warehouse;

import com.wisedata.core.warehouse.dto.AnalyticsReadinessDecision;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/** 问数前置条件未满足时，对用户说明缺什么、如何自行补齐。 */
public final class AskPrerequisitesMessages {

    private AskPrerequisitesMessages() {
    }

    public static String metricClarify(String base, List<String> candidates) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(base)) {
            sb.append(base.trim());
            if (!base.endsWith("。") && !base.endsWith("！") && !base.endsWith("?") && !base.endsWith("？")) {
                sb.append("。");
            }
        }
        if (candidates != null && candidates.size() == 1) {
            sb.append("相近的已发布指标：「").append(candidates.getFirst()).append("」。");
        } else if (candidates != null && candidates.size() > 1) {
            sb.append("相近的已发布指标：").append(String.join("、", candidates)).append("。");
        }
        sb.append("请到「语义 · 指标」发布或选用正确指标，把名称或编码写进问题；");
        sb.append("补齐后可重新提问，或点「再检查问数」；就绪后点「直接问数」执行。");
        return sb.toString();
    }

    public static String metricClarifyOnRetry(String base, List<String> candidates) {
        return "检查后仍无法执行问数。" + metricClarify(base, candidates);
    }

    public static String dataPrerequisites(WarehouseBuildPlan plan, AnalyticsReadinessDecision.Outcome outcome) {
        List<String> parts = new ArrayList<>();
        if (plan != null && plan.getMissingLayers() != null && !plan.getMissingLayers().isEmpty()) {
            parts.add("数仓分层 " + plan.getMissingLayers());
        }
        if (plan != null && plan.getBuildLayers() != null && !plan.getBuildLayers().isEmpty()) {
            parts.add("需建设/跑通 " + plan.getBuildLayers());
        }
        if (plan != null && StringUtils.hasText(plan.getClarifyHint())) {
            parts.add(plan.getClarifyHint().trim());
        }
        if (parts.isEmpty()) {
            parts.add(outcome == AnalyticsReadinessDecision.Outcome.CLARIFY
                    ? "业务口径或数据范围尚需明确"
                    : "问数依赖的数据尚未入仓或未绑定");
        }
        return "暂不能执行问数，还缺：" + String.join("；", parts)
                + "。请到「数据集 / ETL」补全入仓，并在「语义 · 指标」发布且绑定物理数据；"
                + "补齐后重新提问，或点「再检查问数」；就绪后点「直接问数」。"
                + "若需我代为生成清洗 ETL 草案，可回复「确认建仓」。";
    }

    public static String dataPrerequisitesOnRetry(WarehouseBuildPlan plan, AnalyticsReadinessDecision.Outcome outcome) {
        return "检查后仍无法执行问数。" + dataPrerequisites(plan, outcome);
    }

    public static String askReadyConfirmHint() {
        return "条件已满足。请点下方「直接问数」执行；如需仅复核条件请点「再检查问数」。";
    }

    public static String askRecheckOkHint() {
        return "检查通过：维度和指标口径可用，可点「直接问数」重新执行查询。";
    }
}