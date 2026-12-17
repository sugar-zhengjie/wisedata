package com.wisedata.core.quality.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 质量概览。数字都来自当前项目的数据集、监控任务、规则、最近一次执行和告警订阅。 */
@Data
public class DqOverview {
    private String updatedAt;
    /** 还没有任何执行记录时为 null */
    private Integer passPercent;
    private int passed;
    private int failed;
    private int notRun;
    private List<DimensionStat> dimensions = new ArrayList<>();
    private RuleStat rules = new RuleStat();
    private MonitorStat monitors = new MonitorStat();
    private List<ProblemTable> problemTables = new ArrayList<>();
    private Coverage coverage = new Coverage();
    private List<GapRow> gaps = new ArrayList<>();
    /** 最近一次，以及近 7 / 30 / 90 天内的全部执行。 */
    private List<PeriodStat> periods = new ArrayList<>();

    @Data
    public static class DimensionStat {
        private String name;
        private int configured;
        private int passed;
        private int failed;
        private int notRun;
    }

    @Data
    public static class RuleStat {
        private int configured;
        private int enabled;
        private int strong;
        private int weak;
        private int failed;
        private int strongFailed;
        private int weakFailed;
        private int notRun;
    }

    @Data
    public static class MonitorStat {
        private int total;
        private int enabled;
        private int manual;
        private int afterEtl;
        private int fullScope;
        private int partitionScope;
        private int withoutRules;
        private int withoutSubscription;
        private int afterEtlMissingFlow;
    }

    @Data
    public static class ProblemTable {
        private int rank;
        private Long datasetId;
        private String tableName;
        private String location;
        private String monitorName;
        private int failedRules;
        private int strongFailed;
        private int weakFailed;
    }

    @Data
    public static class Coverage {
        private int datasets;
        private int withMonitor;
        private int withoutMonitor;
        private int rulesNeverRun;
        private int failedWithoutAlert;
        private int afterEtlMissingFlow;
    }

    @Data
    public static class PeriodStat {
        private String key;
        private String label;
        /** true 表示按区间内每次执行计数，false 表示每条规则只取最近一次。 */
        private boolean countExecutions;
        private Integer passPercent;
        private int passed;
        private int failed;
        private int strongFailed;
        private int weakFailed;
        private int notRun;
        private int failedWithoutAlert;
        private List<DimensionStat> dimensions = new ArrayList<>();
        private List<ProblemTable> problemTables = new ArrayList<>();
        private List<GapRow> alertGaps = new ArrayList<>();
    }

    @Data
    public static class GapRow {
        private Long datasetId;
        private String tableName;
        private String location;
        private String gap;
    }
}
