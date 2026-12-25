package com.wisedata.core.quality;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.entity.DqAlertSubscription;
import com.wisedata.core.entity.DqCheck;
import com.wisedata.core.entity.DqCheckRun;
import com.wisedata.core.entity.DqMonitor;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.mapper.DqAlertSubscriptionMapper;
import com.wisedata.core.mapper.DqCheckMapper;
import com.wisedata.core.mapper.DqCheckRunMapper;
import com.wisedata.core.mapper.DqMonitorMapper;
import com.wisedata.core.quality.dto.DqAiApplyResult;
import com.wisedata.core.quality.dto.DqCheckView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class QualityMonitorService {

    private final DqMonitorMapper monitorMapper;
    private final DqCheckMapper checkMapper;
    private final DqAlertSubscriptionMapper subscriptionMapper;
    private final DqCheckRunMapper checkRunMapper;
    private final DatasetService datasetService;
    private final DqAlertDispatcher alertDispatcher;
    private final QualityRuleAiService qualityRuleAiService;

    public List<DqMonitor> listMonitors(Long datasetId) {
        var q = new LambdaQueryWrapper<DqMonitor>()
                .eq(DqMonitor::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(DqMonitor::getId);
        if (datasetId != null) {
            q.eq(DqMonitor::getDatasetId, datasetId);
        }
        return monitorMapper.selectList(q);
    }

    public PageResult<DqMonitor> pageMonitors(Long datasetId, PageQuery query) {
        var q = new LambdaQueryWrapper<DqMonitor>()
                .eq(DqMonitor::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(DqMonitor::getId);
        if (datasetId != null) {
            q.eq(DqMonitor::getDatasetId, datasetId);
        }
        return MapperPage.select(monitorMapper, q, query);
    }

    public DqMonitor saveMonitor(DqMonitor monitor) {
        if (monitor.getName() == null || monitor.getName().isBlank()) {
            throw new BizException("请填写监控任务名称");
        }
        if (monitor.getDatasetId() == null) {
            throw new BizException("请选择数据表");
        }
        datasetService.getById(monitor.getDatasetId());
        if (monitor.getDataScope() == null || monitor.getDataScope().isBlank()) {
            monitor.setDataScope("FULL");
        }
        if ("PARTITION".equalsIgnoreCase(monitor.getDataScope())
                && (monitor.getPartitionColumn() == null || monitor.getPartitionColumn().isBlank())) {
            throw new BizException("增量监控需要选择时间字段");
        }
        if (monitor.getTriggerMode() == null || monitor.getTriggerMode().isBlank()) {
            monitor.setTriggerMode("MANUAL");
        }
        if ("AFTER_ETL".equalsIgnoreCase(monitor.getTriggerMode()) && monitor.getFlowId() == null) {
            throw new BizException("ETL 完成后触发需要选择产出任务");
        }
        monitor.setProjectId(ProjectContextHolder.requireProjectId());
        monitor.setUpdatedAt(LocalDateTime.now());
        if (monitor.getEnabled() == null) {
            monitor.setEnabled(true);
        }
        if (monitor.getId() == null) {
            monitor.setCreatedAt(LocalDateTime.now());
            monitorMapper.insert(monitor);
        } else {
            DqMonitor existing = requireMonitor(monitor.getId());
            monitor.setProjectId(existing.getProjectId());
            monitorMapper.updateById(monitor);
        }
        return monitor;
    }

    public void deleteMonitor(Long id) {
        requireMonitor(id);
        checkMapper.delete(new LambdaQueryWrapper<DqCheck>().eq(DqCheck::getMonitorId, id));
        subscriptionMapper.delete(new LambdaQueryWrapper<DqAlertSubscription>().eq(DqAlertSubscription::getMonitorId, id));
        monitorMapper.deleteById(id);
    }

    public List<DqCheckView> listChecks(Long monitorId) {
        requireMonitor(monitorId);
        List<DqCheck> checks = checkMapper.selectList(new LambdaQueryWrapper<DqCheck>()
                .eq(DqCheck::getMonitorId, monitorId)
                .orderByDesc(DqCheck::getId));
        return toCheckViews(monitorId, checks);
    }

    public PageResult<DqCheckView> pageChecks(Long monitorId, PageQuery query) {
        requireMonitor(monitorId);
        PageResult<DqCheck> page = MapperPage.select(checkMapper, new LambdaQueryWrapper<DqCheck>()
                .eq(DqCheck::getMonitorId, monitorId)
                .orderByDesc(DqCheck::getId), query);
        List<DqCheckView> views = toCheckViews(monitorId, page.getRecords());
        return PageResult.of(page.getTotal(), page.getPage(), page.getSize(), views);
    }

    private List<DqCheckView> toCheckViews(Long monitorId, List<DqCheck> checks) {
        Map<Long, DqCheckRun> latest = latestRuns(monitorId);
        List<DqCheckView> views = new ArrayList<>();
        for (DqCheck check : checks) {
            DqCheckView view = new DqCheckView();
            view.setCheck(check);
            view.setSummary(DqRuleCatalog.summarize(check));
            DqCheckRun run = latest.get(check.getId());
            if (run != null) {
                view.setLastStatus(run.getStatus());
                view.setLastDetail(run.getDetail());
            }
            views.add(view);
        }
        return views;
    }

    public DqCheck saveCheck(Long monitorId, DqCheck check) {
        requireMonitor(monitorId);
        check.setMonitorId(monitorId);
        if (check.getRuleType() == null || DqRuleCatalog.find(check.getRuleType()) == null) {
            throw new BizException("请选择质量类型");
        }
        check.setRuleType(check.getRuleType().toUpperCase());
        if (check.getSeverity() == null) {
            check.setSeverity("WEAK");
        }
        if (check.getEnabled() == null) {
            check.setEnabled(true);
        }
        QualityRuleAiService.TemplateName.fill(check, check.getName());
        validateCheck(check);
        if (check.getId() == null) {
            check.setCreatedAt(LocalDateTime.now());
            checkMapper.insert(check);
        } else {
            checkMapper.updateById(check);
        }
        return check;
    }

    public void deleteCheck(Long id) {
        DqCheck check = checkMapper.selectById(id);
        if (check == null) {
            throw new BizException("规则不存在");
        }
        requireMonitor(check.getMonitorId());
        checkMapper.deleteById(id);
    }

    public List<DqAlertSubscription> listSubscriptions(Long monitorId) {
        requireMonitor(monitorId);
        return subscriptionMapper.selectList(new LambdaQueryWrapper<DqAlertSubscription>()
                .eq(DqAlertSubscription::getMonitorId, monitorId)
                .orderByDesc(DqAlertSubscription::getId));
    }

    public PageResult<DqAlertSubscription> pageSubscriptions(Long monitorId, PageQuery query) {
        requireMonitor(monitorId);
        return MapperPage.select(subscriptionMapper, new LambdaQueryWrapper<DqAlertSubscription>()
                .eq(DqAlertSubscription::getMonitorId, monitorId)
                .orderByDesc(DqAlertSubscription::getId), query);
    }

    public DqAlertSubscription saveSubscription(Long monitorId, DqAlertSubscription sub) {
        requireMonitor(monitorId);
        if (sub.getTarget() == null || sub.getTarget().isBlank()) {
            throw new BizException("请填写告警订阅对象");
        }
        if (sub.getChannel() == null || sub.getChannel().isBlank()) {
            throw new BizException("请选择告警渠道");
        }
        if (sub.getSubscriberRole() == null || sub.getSubscriberRole().isBlank()) {
            sub.setSubscriberRole("TABLE_OWNER");
        }
        sub.setMonitorId(monitorId);
        sub.setId(null);
        sub.setCreatedAt(LocalDateTime.now());
        subscriptionMapper.insert(sub);
        return sub;
    }

    public void deleteSubscription(Long id) {
        DqAlertSubscription sub = subscriptionMapper.selectById(id);
        if (sub == null) {
            throw new BizException("订阅不存在");
        }
        requireMonitor(sub.getMonitorId());
        subscriptionMapper.deleteById(id);
    }

    @Transactional
    public DqAiApplyResult applyAi(Long monitorId, String text) {
        DqMonitor monitor = requireMonitor(monitorId);
        DqAiApplyResult result = new DqAiApplyResult();
        if (text == null || text.isBlank()) {
            result.setApplied(false);
            result.setMessage("请先输入要检查的规则，例如：订单号不能为空，金额必须在 0 到 100 万之间。");
            return result;
        }
        List<DqCheck> drafts = qualityRuleAiService.draft(monitor.getDatasetId(), text);
        if (drafts.isEmpty()) {
            result.setApplied(false);
            result.setMessage("无法生成质量规则，未新增。请写明字段、检查标准和允许范围。");
            return result;
        }
        for (DqCheck draft : drafts) {
            draft.setMonitorId(monitorId);
            draft.setCreatedAt(LocalDateTime.now());
            checkMapper.insert(draft);
        }
        result.setApplied(true);
        result.setMessage("已新增 " + drafts.size() + " 条质量规则");
        result.setChecks(listChecks(monitorId));
        return result;
    }

    public List<DqCheckRun> run(Long monitorId) {
        DqMonitor monitor = requireMonitor(monitorId);
        return execute(monitor, false);
    }

    /** ETL 开跑前：只阻断关联到该流程、且含强规则失败的监控。 */
    public void assertStrongGates(Long flowId) {
        if (flowId == null) {
            return;
        }
        List<DqMonitor> monitors = monitorMapper.selectList(new LambdaQueryWrapper<DqMonitor>()
                .eq(DqMonitor::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(DqMonitor::getEnabled, true)
                .eq(DqMonitor::getTriggerMode, "AFTER_ETL")
                .eq(DqMonitor::getFlowId, flowId));
        for (DqMonitor monitor : monitors) {
            List<DqCheckRun> runs = execute(monitor, true);
            for (DqCheckRun run : runs) {
                if (!"PASS".equals(run.getStatus()) && "STRONG".equalsIgnoreCase(run.getSeverity())) {
                    throw new BizException("质量监控阻断 ETL：" + monitor.getName() + " — " + run.getDetail());
                }
            }
        }
    }

    private List<DqCheckRun> execute(DqMonitor monitor, boolean etlGate) {
        List<DqCheck> checks = checkMapper.selectList(new LambdaQueryWrapper<DqCheck>()
                .eq(DqCheck::getMonitorId, monitor.getId())
                .eq(DqCheck::getEnabled, true));
        DsDataset dataset = datasetService.getById(monitor.getDatasetId());
        QueryResult preview;
        try {
            preview = datasetService.previewDataset(monitor.getDatasetId(), 500);
            preview = scope(monitor, preview);
        } catch (Exception e) {
            preview = null;
        }
        List<DqAlertSubscription> subs = listSubscriptions(monitor.getId());
        List<DqCheckRun> runs = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (DqCheck check : checks) {
            DqCheckEvaluator.Result result;
            if (preview == null) {
                result = DqCheckEvaluator.Result.fail(0, "无法读取数据表「" + dataset.getName() + "」");
            } else {
                result = DqCheckEvaluator.evaluate(check, preview, dataset.getRowCount(), now);
            }
            DqCheckRun run = new DqCheckRun();
            run.setMonitorId(monitor.getId());
            run.setCheckId(check.getId());
            run.setStatus(result.pass() ? "PASS" : "FAIL");
            run.setMetricValue(result.metric());
            run.setDetail(result.detail());
            run.setSeverity(check.getSeverity());
            run.setBlockedEtl(etlGate && !result.pass() && "STRONG".equalsIgnoreCase(check.getSeverity()));
            run.setAlertSent(false);
            run.setCreatedAt(now);
            if (!result.pass()) {
                dispatch(subs, monitor, check, result.detail());
                run.setAlertSent(!subs.isEmpty());
            }
            checkRunMapper.insert(run);
            runs.add(run);
        }
        return runs;
    }

    private void dispatch(List<DqAlertSubscription> subs, DqMonitor monitor, DqCheck check, String detail) {
        if (subs.isEmpty()) {
            return;
        }
        String body = "质量监控「" + monitor.getName() + "」规则「" + check.getName() + "」未通过。" + detail;
        String channels = subs.stream().map(this::channelToken).reduce((a, b) -> a + "," + b).orElse("");
        alertDispatcher.dispatch(channels, body);
    }

    private String channelToken(DqAlertSubscription sub) {
        String target = sub.getTarget() == null ? "" : sub.getTarget().trim();
        return switch (sub.getChannel() == null ? "" : sub.getChannel().toUpperCase()) {
            case "WEBHOOK" -> "webhook:" + target;
            case "EMAIL" -> "email:" + target;
            case "WECOM" -> "wecom:" + target;
            default -> "in_app:" + target;
        };
    }

    private QueryResult scope(DqMonitor monitor, QueryResult preview) {
        if (preview == null || preview.getRows() == null || !"PARTITION".equalsIgnoreCase(monitor.getDataScope())) {
            return preview;
        }
        String column = monitor.getPartitionColumn();
        if (column == null || column.isBlank()) {
            return preview;
        }
        LocalDate latest = null;
        for (Map<String, Object> row : preview.getRows()) {
            LocalDateTime time = DqCheckEvaluator.asTime(row.get(column));
            if (time != null && (latest == null || time.toLocalDate().isAfter(latest))) {
                latest = time.toLocalDate();
            }
        }
        if (latest == null) {
            return preview;
        }
        LocalDate day = latest;
        List<Map<String, Object>> kept = preview.getRows().stream().filter(row -> {
            LocalDateTime time = DqCheckEvaluator.asTime(row.get(column));
            return time != null && day.equals(time.toLocalDate());
        }).toList();
        return QueryResult.builder().columns(preview.getColumns()).rows(kept).totalRows(kept.size()).build();
    }

    private Map<Long, DqCheckRun> latestRuns(Long monitorId) {
        List<DqCheckRun> runs = checkRunMapper.selectList(new LambdaQueryWrapper<DqCheckRun>()
                .eq(DqCheckRun::getMonitorId, monitorId)
                .orderByDesc(DqCheckRun::getId));
        Map<Long, DqCheckRun> latest = new LinkedHashMap<>();
        for (DqCheckRun run : runs) {
            latest.putIfAbsent(run.getCheckId(), run);
        }
        return latest;
    }

    private void validateCheck(DqCheck check) {
        if (DqRuleCatalog.needsColumn(check.getRuleType())
                && (check.getColumnName() == null || check.getColumnName().isBlank())) {
            throw new BizException("请选择要检查的字段");
        }
        switch (check.getRuleType()) {
            case DqRuleCatalog.NULL_RATE, DqRuleCatalog.UNIQUENESS, DqRuleCatalog.NUMERIC,
                    DqRuleCatalog.ROW_DUPLICATE, DqRuleCatalog.STALE_SHARE -> {
                if (check.getThreshold() == null || check.getThreshold() < 0 || check.getThreshold() > 1) {
                    throw new BizException("比例要填 0 到 100 之间的百分数");
                }
                if (DqRuleCatalog.STALE_SHARE.equals(check.getRuleType())
                        && (check.getMaxLagHours() == null || check.getMaxLagHours() <= 0)) {
                    throw new BizException("请填写超过多少小时算过期");
                }
            }
            case DqRuleCatalog.VALUE_RANGE, DqRuleCatalog.LENGTH -> {
                if (check.getMinValue() == null && check.getMaxValue() == null) {
                    throw new BizException("请至少填写一边的界限");
                }
                if (check.getMinValue() != null && check.getMaxValue() != null && check.getMinValue() > check.getMaxValue()) {
                    throw new BizException("下限不能大于上限");
                }
                if (DqRuleCatalog.LENGTH.equals(check.getRuleType())
                        && ((check.getMinValue() != null && check.getMinValue() < 0)
                        || (check.getMaxValue() != null && check.getMaxValue() < 0))) {
                    throw new BizException("字符数不能为负");
                }
            }
            case DqRuleCatalog.ROW_COUNT -> {
                if (check.getThreshold() == null || check.getThreshold() <= 0) {
                    throw new BizException("请填写最少行数");
                }
                if (check.getMaxValue() != null && check.getMaxValue() < check.getThreshold()) {
                    throw new BizException("行数上限不能小于下限");
                }
            }
            case DqRuleCatalog.ENUM -> {
                if (check.getEnumValues() == null || check.getEnumValues().isBlank()) {
                    throw new BizException("请填写允许的取值，用逗号分隔");
                }
            }
            case DqRuleCatalog.PATTERN -> {
                if (!DqRuleCatalog.acceptablePattern(check.getEnumValues())) {
                    throw new BizException("请选择格式，或填写一条能识别的表达式");
                }
            }
            case DqRuleCatalog.COLUMN_RELATION -> {
                if (DqRuleCatalog.relation(check.getEnumValues()) == null) {
                    throw new BizException("请选择关系和对侧字段");
                }
            }
            case DqRuleCatalog.CONDITIONAL_PRESENT -> {
                if (DqRuleCatalog.conditional(check.getEnumValues()) == null) {
                    throw new BizException("请填写触发取值，并选择此时必填的字段");
                }
            }
            case DqRuleCatalog.TIMELINESS -> {
                if (check.getMaxLagHours() == null || check.getMaxLagHours() <= 0) {
                    throw new BizException("请填写允许的最大延迟小时数");
                }
            }
            case DqRuleCatalog.NOT_FUTURE -> {
                if (check.getMaxLagHours() != null && check.getMaxLagHours() < 0) {
                    throw new BizException("容差小时不能为负");
                }
            }
            default -> throw new BizException("请选择质量类型");
        }
    }

    private DqMonitor requireMonitor(Long id) {
        DqMonitor monitor = monitorMapper.selectById(id);
        if (monitor == null) {
            throw new BizException("质量监控不存在");
        }
        Long projectId = ProjectContextHolder.requireProjectId();
        if (monitor.getProjectId() != null && !monitor.getProjectId().equals(projectId)) {
            throw new BizException("质量监控不存在");
        }
        return monitor;
    }
}
