package com.wisedata.core.quality;

import com.wisedata.core.entity.DqAlertSubscription;
import com.wisedata.core.entity.DqCheck;
import com.wisedata.core.entity.DqCheckRun;
import com.wisedata.core.entity.DqMonitor;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.quality.dto.DqOverview;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class QualityOverviewAssemblerTest {

    @Test
    void countsExecutionRulesMonitorsAndGapsFromThisSystem() {
        DsDataset orders = dataset(1L, "订单", "ODS", "order");
        DsDataset users = dataset(2L, "用户", "ODS", "user");
        DsDataset stock = dataset(3L, "库存", "DWD", "stock");
        DqMonitor manual = monitor(10L, 1L, "订单日检", "MANUAL", null);
        DqMonitor afterEtl = monitor(11L, 3L, "库存产出", "AFTER_ETL", null);
        DqCheck strong = check(100L, 10L, DqRuleCatalog.NULL_RATE, "STRONG", true);
        DqCheck weak = check(101L, 10L, DqRuleCatalog.UNIQUENESS, "WEAK", true);
        DqCheck never = check(102L, 11L, DqRuleCatalog.TIMELINESS, "WEAK", true);
        DqCheckRun fail = run(100L, 10L, "FAIL");
        DqCheckRun pass = run(101L, 10L, "PASS");
        DqCheckRun olderFail = run(100L, 10L, "FAIL");
        olderFail.setCreatedAt(LocalDateTime.of(2026, 12, 1, 8, 0));
        DqAlertSubscription owner = new DqAlertSubscription();
        owner.setMonitorId(10L);
        owner.setSubscriberRole("TABLE_OWNER");
        owner.setTarget("张三");

        DqOverview overview = QualityOverviewAssembler.assemble(
                List.of(orders, users, stock), List.of(manual, afterEtl), List.of(strong, weak, never),
                List.of(fail, pass, olderFail), List.of(owner), "默认项目", LocalDateTime.of(2026, 12, 17, 8, 0));

        assertEquals(50, overview.getPassPercent());
        assertEquals(1, overview.getPassed());
        assertEquals(1, overview.getFailed());
        assertEquals(1, overview.getNotRun());
        assertEquals(3, overview.getDimensions().size());
        assertEquals("字段缺失", overview.getDimensions().get(0).getName());
        assertEquals(1, overview.getDimensions().get(0).getFailed());
        assertEquals("取值不重复", overview.getDimensions().get(1).getName());
        assertEquals(1, overview.getDimensions().get(1).getPassed());
        assertEquals("最新时间", overview.getDimensions().get(2).getName());
        assertEquals(1, overview.getDimensions().get(2).getNotRun());

        assertEquals(3, overview.getRules().getConfigured());
        assertEquals(1, overview.getRules().getStrongFailed());
        assertEquals(0, overview.getRules().getWeakFailed());
        assertEquals(1, overview.getRules().getNotRun());

        assertEquals(2, overview.getMonitors().getTotal());
        assertEquals(1, overview.getMonitors().getManual());
        assertEquals(1, overview.getMonitors().getAfterEtl());
        assertEquals(1, overview.getMonitors().getAfterEtlMissingFlow());
        assertEquals(1, overview.getMonitors().getWithoutSubscription());

        assertEquals(1, overview.getProblemTables().size());
        assertEquals("订单", overview.getProblemTables().getFirst().getTableName());
        assertEquals(1, overview.getProblemTables().getFirst().getStrongFailed());
        assertEquals("订单日检", overview.getProblemTables().getFirst().getMonitorName());

        assertEquals(3, overview.getCoverage().getDatasets());
        assertEquals(1, overview.getCoverage().getWithoutMonitor());
        assertEquals(1, overview.getCoverage().getRulesNeverRun());
        assertEquals(0, overview.getCoverage().getFailedWithoutAlert());
        assertEquals("未创建监控任务", gap(overview, "用户"));
        assertEquals("产出触发未绑定流程", gap(overview, "库存"));
        assertNull(gap(overview, "订单"));

        DqOverview.PeriodStat latest = period(overview, "latest");
        assertEquals(50, latest.getPassPercent());
        assertEquals(1, latest.getFailed());
        DqOverview.PeriodStat week = period(overview, "d7");
        assertEquals(50, week.getPassPercent());
        assertEquals(1, week.getFailed());
        assertEquals(1, week.getProblemTables().getFirst().getFailedRules());
        DqOverview.PeriodStat month = period(overview, "d30");
        assertEquals(33, month.getPassPercent());
        assertEquals(2, month.getFailed());
        assertEquals(1, month.getPassed());
        assertEquals(1, month.getNotRun());
        assertEquals(2, month.getStrongFailed());
        assertEquals(2, month.getProblemTables().getFirst().getStrongFailed());
        assertEquals("字段缺失", month.getDimensions().getFirst().getName());
        assertEquals(2, month.getDimensions().getFirst().getFailed());
    }

    private static DqOverview.PeriodStat period(DqOverview overview, String key) {
        return overview.getPeriods().stream().filter(item -> key.equals(item.getKey())).findFirst().orElseThrow();
    }

    private static String gap(DqOverview overview, String table) {
        return overview.getGaps().stream()
                .filter(row -> table.equals(row.getTableName()))
                .map(DqOverview.GapRow::getGap)
                .findFirst()
                .orElse(null);
    }

    private static DsDataset dataset(Long id, String name, String layer, String code) {
        DsDataset dataset = new DsDataset();
        dataset.setId(id);
        dataset.setName(name);
        dataset.setLayer(layer);
        dataset.setCode(code);
        return dataset;
    }

    private static DqMonitor monitor(Long id, Long datasetId, String name, String trigger, Long flowId) {
        DqMonitor monitor = new DqMonitor();
        monitor.setId(id);
        monitor.setDatasetId(datasetId);
        monitor.setName(name);
        monitor.setEnabled(true);
        monitor.setTriggerMode(trigger);
        monitor.setFlowId(flowId);
        monitor.setDataScope("FULL");
        return monitor;
    }

    private static DqCheck check(Long id, Long monitorId, String type, String severity, boolean enabled) {
        DqCheck check = new DqCheck();
        check.setId(id);
        check.setMonitorId(monitorId);
        check.setRuleType(type);
        check.setSeverity(severity);
        check.setEnabled(enabled);
        return check;
    }

    private static DqCheckRun run(Long checkId, Long monitorId, String status) {
        DqCheckRun run = new DqCheckRun();
        run.setCheckId(checkId);
        run.setMonitorId(monitorId);
        run.setStatus(status);
        run.setCreatedAt(LocalDateTime.of(2026, 12, 17, 8, 0));
        return run;
    }
}
