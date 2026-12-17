package com.wisedata.core.quality;

import com.wisedata.core.entity.DqAlertSubscription;
import com.wisedata.core.entity.DqCheck;
import com.wisedata.core.entity.DqCheckRun;
import com.wisedata.core.entity.DqMonitor;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.quality.dto.DqOverview;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 按当前项目的监控任务、规则、最近一次执行，以及近 7 / 30 / 90 天内的全部执行汇总。 */
public final class QualityOverviewAssembler {

    private QualityOverviewAssembler() {
    }

    public static DqOverview assemble(List<DsDataset> datasets, List<DqMonitor> monitors, List<DqCheck> checks,
                                      List<DqCheckRun> runsNewestFirst, List<DqAlertSubscription> subscriptions,
                                      String projectLabel, LocalDateTime now) {
        Map<Long, DqMonitor> monitorById = new HashMap<>();
        Map<Long, List<DqMonitor>> monitorsByDataset = new HashMap<>();
        for (DqMonitor monitor : monitors) {
            monitorById.put(monitor.getId(), monitor);
            if (monitor.getDatasetId() != null) {
                monitorsByDataset.computeIfAbsent(monitor.getDatasetId(), k -> new ArrayList<>()).add(monitor);
            }
        }
        Map<Long, DqCheckRun> latest = new LinkedHashMap<>();
        for (DqCheckRun run : runsNewestFirst) {
            latest.putIfAbsent(run.getCheckId(), run);
        }
        Map<Long, List<DqCheck>> checksByMonitor = new HashMap<>();
        Map<Long, List<DqCheck>> checksByDataset = new HashMap<>();
        for (DqCheck check : checks) {
            DqMonitor monitor = monitorById.get(check.getMonitorId());
            if (monitor == null) {
                continue;
            }
            checksByMonitor.computeIfAbsent(monitor.getId(), k -> new ArrayList<>()).add(check);
            checksByDataset.computeIfAbsent(monitor.getDatasetId(), k -> new ArrayList<>()).add(check);
        }
        Map<Long, List<DqAlertSubscription>> subsByMonitor = new HashMap<>();
        for (DqAlertSubscription sub : subscriptions) {
            subsByMonitor.computeIfAbsent(sub.getMonitorId(), k -> new ArrayList<>()).add(sub);
        }

        DqOverview overview = new DqOverview();
        overview.setUpdatedAt(now == null ? null : now.toLocalDate().toString());
        fillExecution(overview, checks, latest, monitorById);
        overview.setDimensions(dimensions(checks, latest, monitorById));
        overview.setRules(ruleStat(checks, latest, monitorById));
        overview.setMonitors(monitorStat(monitors, checksByMonitor, subsByMonitor));
        overview.setProblemTables(problemTables(datasets, checksByDataset, latest, monitorById, projectLabel));
        overview.setCoverage(coverage(datasets, monitors, checks, latest, monitorById, subsByMonitor, monitorsByDataset));
        overview.setGaps(gaps(datasets, monitorsByDataset, checksByDataset, checksByMonitor, latest, projectLabel));
        Map<Long, DqCheck> checkById = new HashMap<>();
        for (DqCheck check : checks) {
            if (monitorById.containsKey(check.getMonitorId())) {
                checkById.put(check.getId(), check);
            }
        }
        LocalDateTime clock = now == null ? LocalDateTime.now() : now;
        overview.setPeriods(List.of(
                period("latest", "最近一次", false, new ArrayList<>(latest.values()), checks, checkById, datasets, monitorById, subsByMonitor, projectLabel),
                period("d7", "近7天", true, runsSince(runsNewestFirst, clock.minusDays(7)), checks, checkById, datasets, monitorById, subsByMonitor, projectLabel),
                period("d30", "近30天", true, runsSince(runsNewestFirst, clock.minusDays(30)), checks, checkById, datasets, monitorById, subsByMonitor, projectLabel),
                period("d90", "近90天", true, runsSince(runsNewestFirst, clock.minusDays(90)), checks, checkById, datasets, monitorById, subsByMonitor, projectLabel)));
        return overview;
    }

    private static List<DqCheckRun> runsSince(List<DqCheckRun> runs, LocalDateTime since) {
        List<DqCheckRun> kept = new ArrayList<>();
        for (DqCheckRun run : runs) {
            if (run.getCreatedAt() != null && !run.getCreatedAt().isBefore(since)) {
                kept.add(run);
            }
        }
        return kept;
    }

    private static DqOverview.PeriodStat period(String key, String label, boolean countExecutions, List<DqCheckRun> scoped,
                                                List<DqCheck> checks, Map<Long, DqCheck> checkById,
                                                List<DsDataset> datasets, Map<Long, DqMonitor> monitorById,
                                                Map<Long, List<DqAlertSubscription>> subsByMonitor,
                                                String projectLabel) {
        DqOverview.PeriodStat stat = new DqOverview.PeriodStat();
        stat.setKey(key);
        stat.setLabel(label);
        stat.setCountExecutions(countExecutions);
        int passed = 0;
        int failed = 0;
        int strongFailed = 0;
        int weakFailed = 0;
        Set<Long> seen = new HashSet<>();
        Set<Long> failedMonitors = new HashSet<>();
        for (DqCheckRun run : scoped) {
            DqCheck check = checkById.get(run.getCheckId());
            if (check == null) {
                continue;
            }
            seen.add(check.getId());
            if ("PASS".equals(run.getStatus())) {
                passed++;
            } else {
                failed++;
                if ("STRONG".equalsIgnoreCase(check.getSeverity())) {
                    strongFailed++;
                } else {
                    weakFailed++;
                }
                DqMonitor monitor = monitorById.get(check.getMonitorId());
                if (monitor != null && subsByMonitor.getOrDefault(monitor.getId(), List.of()).isEmpty()) {
                    failedMonitors.add(monitor.getId());
                }
            }
        }
        int notRun = 0;
        for (DqCheck check : checks) {
            if (monitorById.get(check.getMonitorId()) != null && !seen.contains(check.getId())) {
                notRun++;
            }
        }
        stat.setPassed(passed);
        stat.setFailed(failed);
        stat.setStrongFailed(strongFailed);
        stat.setWeakFailed(weakFailed);
        stat.setNotRun(notRun);
        int executed = passed + failed;
        stat.setPassPercent(executed == 0 ? null : (int) Math.round(passed * 100.0 / executed));
        stat.setFailedWithoutAlert(failedMonitors.size());
        stat.setDimensions(dimensions(checks, runsAsLatest(scoped, countExecutions), monitorById, countExecutions, scoped, checkById));
        stat.setProblemTables(problemTablesFromRuns(datasets, scoped, checkById, monitorById, projectLabel));
        stat.setAlertGaps(alertGaps(datasets, scoped, checkById, monitorById, subsByMonitor, projectLabel));
        return stat;
    }

    /** 区间统计按每次执行累加；最近一次仍是每条规则一条。 */
    private static Map<Long, DqCheckRun> runsAsLatest(List<DqCheckRun> scoped, boolean countExecutions) {
        if (countExecutions) {
            return Map.of();
        }
        Map<Long, DqCheckRun> latest = new LinkedHashMap<>();
        for (DqCheckRun run : scoped) {
            latest.putIfAbsent(run.getCheckId(), run);
        }
        return latest;
    }

    private static void fillExecution(DqOverview overview, List<DqCheck> checks, Map<Long, DqCheckRun> latest,
                                      Map<Long, DqMonitor> monitorById) {
        int passed = 0;
        int failed = 0;
        int notRun = 0;
        for (DqCheck check : checks) {
            if (monitorById.get(check.getMonitorId()) == null) {
                continue;
            }
            DqCheckRun run = latest.get(check.getId());
            if (run == null) {
                notRun++;
            } else if ("PASS".equals(run.getStatus())) {
                passed++;
            } else {
                failed++;
            }
        }
        overview.setPassed(passed);
        overview.setFailed(failed);
        overview.setNotRun(notRun);
        int executed = passed + failed;
        overview.setPassPercent(executed == 0 ? null : (int) Math.round(passed * 100.0 / executed));
    }

    private static List<DqOverview.DimensionStat> dimensions(List<DqCheck> checks, Map<Long, DqCheckRun> latest,
                                                             Map<Long, DqMonitor> monitorById) {
        return dimensions(checks, latest, monitorById, false, List.of(), Map.of());
    }

    private static List<DqOverview.DimensionStat> dimensions(List<DqCheck> checks, Map<Long, DqCheckRun> latest,
                                                             Map<Long, DqMonitor> monitorById, boolean countExecutions,
                                                             List<DqCheckRun> scoped, Map<Long, DqCheck> checkById) {
        Map<String, DqOverview.DimensionStat> stats = new LinkedHashMap<>();
        for (DqRuleCatalog.Template template : DqRuleCatalog.templates()) {
            DqOverview.DimensionStat stat = new DqOverview.DimensionStat();
            stat.setName(template.name());
            stats.put(template.type(), stat);
        }
        for (DqCheck check : checks) {
            if (monitorById.get(check.getMonitorId()) == null || check.getRuleType() == null) {
                continue;
            }
            DqOverview.DimensionStat stat = stats.get(check.getRuleType().trim().toUpperCase(Locale.ROOT));
            if (stat == null) {
                continue;
            }
            stat.setConfigured(stat.getConfigured() + 1);
            if (countExecutions) {
                continue;
            }
            DqCheckRun run = latest.get(check.getId());
            if (run == null) {
                stat.setNotRun(stat.getNotRun() + 1);
            } else if ("PASS".equals(run.getStatus())) {
                stat.setPassed(stat.getPassed() + 1);
            } else {
                stat.setFailed(stat.getFailed() + 1);
            }
        }
        if (countExecutions) {
            Set<Long> seen = new HashSet<>();
            for (DqCheckRun run : scoped) {
                DqCheck check = checkById.get(run.getCheckId());
                if (check == null || check.getRuleType() == null) {
                    continue;
                }
                DqOverview.DimensionStat stat = stats.get(check.getRuleType().trim().toUpperCase(Locale.ROOT));
                if (stat == null) {
                    continue;
                }
                seen.add(check.getId());
                if ("PASS".equals(run.getStatus())) {
                    stat.setPassed(stat.getPassed() + 1);
                } else {
                    stat.setFailed(stat.getFailed() + 1);
                }
            }
            for (DqCheck check : checks) {
                if (monitorById.get(check.getMonitorId()) == null || check.getRuleType() == null || seen.contains(check.getId())) {
                    continue;
                }
                DqOverview.DimensionStat stat = stats.get(check.getRuleType().trim().toUpperCase(Locale.ROOT));
                if (stat != null) {
                    stat.setNotRun(stat.getNotRun() + 1);
                }
            }
        }
        return stats.values().stream().filter(stat -> stat.getConfigured() > 0).toList();
    }

    private static DqOverview.RuleStat ruleStat(List<DqCheck> checks, Map<Long, DqCheckRun> latest,
                                                Map<Long, DqMonitor> monitorById) {
        DqOverview.RuleStat stat = new DqOverview.RuleStat();
        for (DqCheck check : checks) {
            DqMonitor monitor = monitorById.get(check.getMonitorId());
            if (monitor == null) {
                continue;
            }
            stat.setConfigured(stat.getConfigured() + 1);
            if (isEnabled(check, monitor)) {
                stat.setEnabled(stat.getEnabled() + 1);
            }
            boolean strong = "STRONG".equalsIgnoreCase(check.getSeverity());
            if (strong) {
                stat.setStrong(stat.getStrong() + 1);
            } else {
                stat.setWeak(stat.getWeak() + 1);
            }
            DqCheckRun run = latest.get(check.getId());
            if (run == null) {
                stat.setNotRun(stat.getNotRun() + 1);
            } else if (!"PASS".equals(run.getStatus())) {
                stat.setFailed(stat.getFailed() + 1);
                if (strong) {
                    stat.setStrongFailed(stat.getStrongFailed() + 1);
                } else {
                    stat.setWeakFailed(stat.getWeakFailed() + 1);
                }
            }
        }
        return stat;
    }

    private static DqOverview.MonitorStat monitorStat(List<DqMonitor> monitors, Map<Long, List<DqCheck>> checksByMonitor,
                                                      Map<Long, List<DqAlertSubscription>> subsByMonitor) {
        DqOverview.MonitorStat stat = new DqOverview.MonitorStat();
        stat.setTotal(monitors.size());
        for (DqMonitor monitor : monitors) {
            if (!Boolean.FALSE.equals(monitor.getEnabled())) {
                stat.setEnabled(stat.getEnabled() + 1);
            }
            if ("AFTER_ETL".equalsIgnoreCase(monitor.getTriggerMode())) {
                stat.setAfterEtl(stat.getAfterEtl() + 1);
                if (monitor.getFlowId() == null) {
                    stat.setAfterEtlMissingFlow(stat.getAfterEtlMissingFlow() + 1);
                }
            } else {
                stat.setManual(stat.getManual() + 1);
            }
            if ("PARTITION".equalsIgnoreCase(monitor.getDataScope())) {
                stat.setPartitionScope(stat.getPartitionScope() + 1);
            } else {
                stat.setFullScope(stat.getFullScope() + 1);
            }
            if (checksByMonitor.getOrDefault(monitor.getId(), List.of()).isEmpty()) {
                stat.setWithoutRules(stat.getWithoutRules() + 1);
            }
            if (subsByMonitor.getOrDefault(monitor.getId(), List.of()).isEmpty()) {
                stat.setWithoutSubscription(stat.getWithoutSubscription() + 1);
            }
        }
        return stat;
    }

    private static List<DqOverview.ProblemTable> problemTables(List<DsDataset> datasets,
                                                               Map<Long, List<DqCheck>> checksByDataset,
                                                               Map<Long, DqCheckRun> latest,
                                                               Map<Long, DqMonitor> monitorById,
                                                               String projectLabel) {
        List<DqOverview.ProblemTable> rows = new ArrayList<>();
        for (DsDataset dataset : datasets) {
            int failed = 0;
            int strong = 0;
            int weak = 0;
            Set<String> names = new HashSet<>();
            for (DqCheck check : checksByDataset.getOrDefault(dataset.getId(), List.of())) {
                DqCheckRun run = latest.get(check.getId());
                if (run == null || "PASS".equals(run.getStatus())) {
                    continue;
                }
                failed++;
                if ("STRONG".equalsIgnoreCase(check.getSeverity())) {
                    strong++;
                } else {
                    weak++;
                }
                DqMonitor monitor = monitorById.get(check.getMonitorId());
                if (monitor != null && monitor.getName() != null && !monitor.getName().isBlank()) {
                    names.add(monitor.getName());
                }
            }
            if (failed == 0) {
                continue;
            }
            DqOverview.ProblemTable row = new DqOverview.ProblemTable();
            row.setDatasetId(dataset.getId());
            row.setTableName(dataset.getName());
            row.setLocation(location(projectLabel, dataset));
            row.setMonitorName(names.isEmpty() ? "-" : String.join("、", names));
            row.setFailedRules(failed);
            row.setStrongFailed(strong);
            row.setWeakFailed(weak);
            rows.add(row);
        }
        rows.sort(Comparator.comparingInt(DqOverview.ProblemTable::getFailedRules).reversed()
                .thenComparing(DqOverview.ProblemTable::getStrongFailed, Comparator.reverseOrder()));
        int rank = 1;
        List<DqOverview.ProblemTable> top = new ArrayList<>();
        for (DqOverview.ProblemTable row : rows) {
            if (top.size() >= 8) {
                break;
            }
            row.setRank(rank++);
            top.add(row);
        }
        return top;
    }

    private static List<DqOverview.ProblemTable> problemTablesFromRuns(List<DsDataset> datasets, List<DqCheckRun> scoped,
                                                                       Map<Long, DqCheck> checkById,
                                                                       Map<Long, DqMonitor> monitorById,
                                                                       String projectLabel) {
        Map<Long, DsDataset> datasetById = new HashMap<>();
        for (DsDataset dataset : datasets) {
            datasetById.put(dataset.getId(), dataset);
        }
        Map<Long, int[]> counts = new LinkedHashMap<>();
        Map<Long, Set<String>> names = new HashMap<>();
        for (DqCheckRun run : scoped) {
            if (run == null || "PASS".equals(run.getStatus())) {
                continue;
            }
            DqCheck check = checkById.get(run.getCheckId());
            if (check == null) {
                continue;
            }
            DqMonitor monitor = monitorById.get(check.getMonitorId());
            if (monitor == null || monitor.getDatasetId() == null || !datasetById.containsKey(monitor.getDatasetId())) {
                continue;
            }
            int[] count = counts.computeIfAbsent(monitor.getDatasetId(), k -> new int[3]);
            count[0]++;
            if ("STRONG".equalsIgnoreCase(check.getSeverity())) {
                count[1]++;
            } else {
                count[2]++;
            }
            if (monitor.getName() != null && !monitor.getName().isBlank()) {
                names.computeIfAbsent(monitor.getDatasetId(), k -> new LinkedHashSet<>()).add(monitor.getName());
            }
        }
        List<DqOverview.ProblemTable> rows = new ArrayList<>();
        for (Map.Entry<Long, int[]> entry : counts.entrySet()) {
            DsDataset dataset = datasetById.get(entry.getKey());
            int[] count = entry.getValue();
            Set<String> monitorNames = names.getOrDefault(entry.getKey(), Set.of());
            DqOverview.ProblemTable row = new DqOverview.ProblemTable();
            row.setDatasetId(dataset.getId());
            row.setTableName(dataset.getName());
            row.setLocation(location(projectLabel, dataset));
            row.setMonitorName(monitorNames.isEmpty() ? "-" : String.join("、", monitorNames));
            row.setFailedRules(count[0]);
            row.setStrongFailed(count[1]);
            row.setWeakFailed(count[2]);
            rows.add(row);
        }
        rows.sort(Comparator.comparingInt(DqOverview.ProblemTable::getFailedRules).reversed()
                .thenComparing(DqOverview.ProblemTable::getStrongFailed, Comparator.reverseOrder()));
        int rank = 1;
        List<DqOverview.ProblemTable> top = new ArrayList<>();
        for (DqOverview.ProblemTable row : rows) {
            if (top.size() >= 8) {
                break;
            }
            row.setRank(rank++);
            top.add(row);
        }
        return top;
    }

    private static List<DqOverview.GapRow> alertGaps(List<DsDataset> datasets, List<DqCheckRun> scoped,
                                                     Map<Long, DqCheck> checkById, Map<Long, DqMonitor> monitorById,
                                                     Map<Long, List<DqAlertSubscription>> subsByMonitor,
                                                     String projectLabel) {
        Map<Long, DsDataset> datasetById = new HashMap<>();
        for (DsDataset dataset : datasets) {
            datasetById.put(dataset.getId(), dataset);
        }
        Set<Long> datasetIds = new LinkedHashSet<>();
        for (DqCheckRun run : scoped) {
            if (run == null || "PASS".equals(run.getStatus())) {
                continue;
            }
            DqCheck check = checkById.get(run.getCheckId());
            if (check == null) {
                continue;
            }
            DqMonitor monitor = monitorById.get(check.getMonitorId());
            if (monitor == null || monitor.getDatasetId() == null) {
                continue;
            }
            if (subsByMonitor.getOrDefault(monitor.getId(), List.of()).isEmpty()) {
                datasetIds.add(monitor.getDatasetId());
            }
        }
        List<DqOverview.GapRow> rows = new ArrayList<>();
        for (Long datasetId : datasetIds) {
            DsDataset dataset = datasetById.get(datasetId);
            if (dataset == null) {
                continue;
            }
            DqOverview.GapRow row = new DqOverview.GapRow();
            row.setDatasetId(dataset.getId());
            row.setTableName(dataset.getName());
            row.setLocation(location(projectLabel, dataset));
            row.setGap("存在未通过记录，未配置告警订阅");
            rows.add(row);
        }
        rows.sort(Comparator.comparing(DqOverview.GapRow::getTableName, Comparator.nullsLast(String::compareTo)));
        return rows;
    }

    private static DqOverview.Coverage coverage(List<DsDataset> datasets, List<DqMonitor> monitors, List<DqCheck> checks,
                                                Map<Long, DqCheckRun> latest, Map<Long, DqMonitor> monitorById,
                                                Map<Long, List<DqAlertSubscription>> subsByMonitor,
                                                Map<Long, List<DqMonitor>> monitorsByDataset) {
        DqOverview.Coverage coverage = new DqOverview.Coverage();
        coverage.setDatasets(datasets.size());
        int withMonitor = 0;
        for (DsDataset dataset : datasets) {
            if (!monitorsByDataset.getOrDefault(dataset.getId(), List.of()).isEmpty()) {
                withMonitor++;
            }
        }
        coverage.setWithMonitor(withMonitor);
        coverage.setWithoutMonitor(datasets.size() - withMonitor);
        int neverRun = 0;
        Set<Long> failedMonitors = new HashSet<>();
        for (DqCheck check : checks) {
            DqMonitor monitor = monitorById.get(check.getMonitorId());
            if (monitor == null) {
                continue;
            }
            DqCheckRun run = latest.get(check.getId());
            if (run == null) {
                neverRun++;
            } else if (!"PASS".equals(run.getStatus())
                    && subsByMonitor.getOrDefault(monitor.getId(), List.of()).isEmpty()) {
                failedMonitors.add(monitor.getId());
            }
        }
        coverage.setRulesNeverRun(neverRun);
        coverage.setFailedWithoutAlert(failedMonitors.size());
        int missingFlow = 0;
        for (DqMonitor monitor : monitors) {
            if ("AFTER_ETL".equalsIgnoreCase(monitor.getTriggerMode()) && monitor.getFlowId() == null) {
                missingFlow++;
            }
        }
        coverage.setAfterEtlMissingFlow(missingFlow);
        return coverage;
    }

    private static List<DqOverview.GapRow> gaps(List<DsDataset> datasets,
                                                Map<Long, List<DqMonitor>> monitorsByDataset,
                                                Map<Long, List<DqCheck>> checksByDataset,
                                                Map<Long, List<DqCheck>> checksByMonitor,
                                                Map<Long, DqCheckRun> latest,
                                                String projectLabel) {
        List<DqOverview.GapRow> rows = new ArrayList<>();
        for (DsDataset dataset : datasets) {
            String gap = gapOf(dataset.getId(), monitorsByDataset, checksByDataset, checksByMonitor, latest);
            if (gap == null) {
                continue;
            }
            DqOverview.GapRow row = new DqOverview.GapRow();
            row.setDatasetId(dataset.getId());
            row.setTableName(dataset.getName());
            row.setLocation(location(projectLabel, dataset));
            row.setGap(gap);
            rows.add(row);
        }
        rows.sort(Comparator.comparingInt((DqOverview.GapRow row) -> gapRank(row.getGap()))
                .thenComparing(DqOverview.GapRow::getTableName, Comparator.nullsLast(String::compareTo)));
        return rows.size() > 20 ? new ArrayList<>(rows.subList(0, 20)) : rows;
    }

    private static String gapOf(Long datasetId, Map<Long, List<DqMonitor>> monitorsByDataset,
                                Map<Long, List<DqCheck>> checksByDataset, Map<Long, List<DqCheck>> checksByMonitor,
                                Map<Long, DqCheckRun> latest) {
        List<DqMonitor> monitors = monitorsByDataset.getOrDefault(datasetId, List.of());
        if (monitors.isEmpty()) {
            return "未创建监控任务";
        }
        boolean anyRule = false;
        boolean anyRun = false;
        boolean missingFlow = false;
        for (DqMonitor monitor : monitors) {
            if ("AFTER_ETL".equalsIgnoreCase(monitor.getTriggerMode()) && monitor.getFlowId() == null) {
                missingFlow = true;
            }
            List<DqCheck> list = checksByMonitor.getOrDefault(monitor.getId(), List.of());
            if (!list.isEmpty()) {
                anyRule = true;
            }
            for (DqCheck check : list) {
                if (latest.get(check.getId()) != null) {
                    anyRun = true;
                }
            }
        }
        if (!anyRule && checksByDataset.getOrDefault(datasetId, List.of()).isEmpty()) {
            return "监控任务未配置规则";
        }
        if (missingFlow) {
            return "产出触发未绑定流程";
        }
        if (!anyRun) {
            return "规则无执行记录";
        }
        return null;
    }

    private static int gapRank(String gap) {
        return switch (gap) {
            case "未创建监控任务" -> 0;
            case "监控任务未配置规则" -> 1;
            case "产出触发未绑定流程" -> 2;
            case "规则无执行记录" -> 3;
            case "存在未通过记录，未配置告警订阅" -> 4;
            default -> 9;
        };
    }

    private static boolean isEnabled(DqCheck check, DqMonitor monitor) {
        return !Boolean.FALSE.equals(check.getEnabled()) && !Boolean.FALSE.equals(monitor.getEnabled());
    }

    private static String location(String projectLabel, DsDataset dataset) {
        String layer = dataset.getLayer() == null || dataset.getLayer().isBlank() ? "-" : dataset.getLayer();
        String code = dataset.getCode() == null ? "" : dataset.getCode();
        String project = projectLabel == null || projectLabel.isBlank() ? "当前项目" : projectLabel;
        return project + " / " + layer + (code.isBlank() ? "" : " · " + code);
    }
}
