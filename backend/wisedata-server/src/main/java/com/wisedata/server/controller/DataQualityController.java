package com.wisedata.server.controller;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.core.entity.DqAlertSubscription;
import com.wisedata.core.entity.DqAnomalyProfile;
import com.wisedata.core.entity.DqCheck;
import com.wisedata.core.entity.DqCheckRun;
import com.wisedata.core.entity.DqMonitor;
import com.wisedata.core.entity.DqProfileRun;
import com.wisedata.core.entity.DqRule;
import com.wisedata.core.entity.DqRuleRun;
import com.wisedata.core.quality.DataQualityService;
import com.wisedata.core.quality.DqRuleCatalog;
import com.wisedata.core.quality.QualityMonitorService;
import com.wisedata.core.quality.QualityOverviewService;
import com.wisedata.core.quality.dto.DqAiApplyResult;
import com.wisedata.core.quality.dto.DqCheckView;
import com.wisedata.core.quality.dto.DqOverview;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/quality")
@RequiredArgsConstructor
public class DataQualityController {

    private final DataQualityService dataQualityService;
    private final QualityMonitorService qualityMonitorService;
    private final QualityOverviewService qualityOverviewService;

    @GetMapping("/overview")
    public R<DqOverview> overview() {
        return R.ok(qualityOverviewService.overview());
    }

    @GetMapping("/templates")
    public R<List<DqRuleCatalog.Template>> templates() {
        return R.ok(DqRuleCatalog.templates());
    }

    @GetMapping("/monitors")
    public R<PageResult<DqMonitor>> monitors(@RequestParam(required = false) Long datasetId,
                                             @RequestParam(defaultValue = "1") Long page,
                                             @RequestParam(defaultValue = "20") Long size) {
        return R.ok(qualityMonitorService.pageMonitors(datasetId, PageQuery.of(page, size)));
    }

    @PostMapping("/monitors")
    public R<DqMonitor> saveMonitor(@RequestBody DqMonitor monitor) {
        return R.ok(qualityMonitorService.saveMonitor(monitor));
    }

    @DeleteMapping("/monitors/{id}")
    public R<Void> deleteMonitor(@PathVariable Long id) {
        qualityMonitorService.deleteMonitor(id);
        return R.ok();
    }

    @GetMapping("/monitors/{id}/checks")
    public R<PageResult<DqCheckView>> checks(@PathVariable Long id,
                                             @RequestParam(defaultValue = "1") Long page,
                                             @RequestParam(defaultValue = "20") Long size) {
        return R.ok(qualityMonitorService.pageChecks(id, PageQuery.of(page, size)));
    }

    @PostMapping("/monitors/{id}/checks")
    public R<DqCheck> saveCheck(@PathVariable Long id, @RequestBody DqCheck check) {
        return R.ok(qualityMonitorService.saveCheck(id, check));
    }

    @DeleteMapping("/checks/{id}")
    public R<Void> deleteCheck(@PathVariable Long id) {
        qualityMonitorService.deleteCheck(id);
        return R.ok();
    }

    @PostMapping("/monitors/{id}/ai-apply")
    public R<DqAiApplyResult> aiApply(@PathVariable Long id, @RequestBody Map<String, String> body) {
        String text = body != null ? body.get("text") : null;
        return R.ok(qualityMonitorService.applyAi(id, text));
    }

    @GetMapping("/monitors/{id}/subscriptions")
    public R<PageResult<DqAlertSubscription>> subscriptions(@PathVariable Long id,
                                                            @RequestParam(defaultValue = "1") Long page,
                                                            @RequestParam(defaultValue = "20") Long size) {
        return R.ok(qualityMonitorService.pageSubscriptions(id, PageQuery.of(page, size)));
    }

    @PostMapping("/monitors/{id}/subscriptions")
    public R<DqAlertSubscription> saveSubscription(@PathVariable Long id, @RequestBody DqAlertSubscription sub) {
        return R.ok(qualityMonitorService.saveSubscription(id, sub));
    }

    @DeleteMapping("/subscriptions/{id}")
    public R<Void> deleteSubscription(@PathVariable Long id) {
        qualityMonitorService.deleteSubscription(id);
        return R.ok();
    }

    @PostMapping("/monitors/{id}/run")
    public R<List<DqCheckRun>> runMonitor(@PathVariable Long id) {
        return R.ok(qualityMonitorService.run(id));
    }

    @GetMapping("/rules")
    public R<PageResult<DqRule>> rules(@RequestParam(defaultValue = "1") Long page,
                                       @RequestParam(defaultValue = "20") Long size) {
        return R.ok(dataQualityService.pageRules(PageQuery.of(page, size)));
    }

    @PostMapping("/rules")
    public R<DqRule> save(@RequestBody DqRule rule) {
        return R.ok(dataQualityService.saveRule(rule));
    }

    @PostMapping("/rules/{id}/run")
    public R<DqRuleRun> run(@PathVariable Long id) {
        return R.ok(dataQualityService.executeRule(id));
    }

    @PostMapping("/anomaly/{datasetId}/enable")
    public R<DqAnomalyProfile> enableAnomaly(@PathVariable Long datasetId) {
        return R.ok(dataQualityService.enableSchemaAnomaly(datasetId));
    }

    @PostMapping("/profile/{datasetId}")
    public R<DqProfileRun> profile(@PathVariable Long datasetId,
                                   @RequestParam(defaultValue = "SNAPSHOT") String mode) {
        return R.ok(dataQualityService.profile(datasetId, mode));
    }
}