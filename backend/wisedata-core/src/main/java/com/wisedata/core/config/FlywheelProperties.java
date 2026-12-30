package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "wisedata.flywheel")
public class FlywheelProperties {
    /** Golden 回归通过率下限，低于则写入 GOLDEN_FAIL 建议 */
    private double goldenPassRateThreshold = 1.0;
    /** Insight 扫描窗口（天） */
    private int insightWindowDays = 7;
    private int termGapRepeatThreshold = 3;
    private int dqBlockRepeatThreshold = 3;
    private int needEtlCountThreshold = 3;
    /** 全局全自动反哺开关（生产默认关闭，可按项目覆盖） */
    private boolean autoApplyEnabled = false;
    private int autoApplyIntervalMinutes = 15;
    private int maxActionsPerRun = 10;
    /** 逗号分隔的 insight 类型白名单 */
    private String allowedInsightTypes = "TERM_GAP,NEED_ETL,GOLDEN_FAIL,VERIFIED_PROMOTE";
    private boolean autoPromoteVerified = true;
    private int verifiedPromoteHitThreshold = 5;
    private boolean goldenAfterEtl = true;
    /** 项目级覆盖：flywheelAutoApply=true 时即便全局关闭也执行 */
    private boolean projectOverrideEnabled = true;
    /** 全局关闭时仍可全自动的项目 ID 列表（逗号分隔） */
    private String autoApplyProjectIds = "";
    /** 仅记录 execute_replan / result_suspicious 类 insight，不自动改 DSL（默认关） */
    private boolean autoApplyExecuteRetryInsights = false;

    public boolean isInsightTypeAllowed(String insightType) {
        if (insightType == null || allowedInsightTypes == null || allowedInsightTypes.isBlank()) {
            return false;
        }
        for (String part : allowedInsightTypes.split(",")) {
            if (insightType.equalsIgnoreCase(part.trim())) {
                return true;
            }
        }
        return false;
    }
}