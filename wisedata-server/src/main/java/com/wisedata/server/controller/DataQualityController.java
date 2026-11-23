package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.entity.DqAnomalyProfile;
import com.wisedata.core.entity.DqProfileRun;
import com.wisedata.core.entity.DqRule;
import com.wisedata.core.entity.DqRuleRun;
import com.wisedata.core.quality.DataQualityService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/quality")
@RequiredArgsConstructor
public class DataQualityController {

    private final DataQualityService dataQualityService;

    @GetMapping("/rules")
    public R<List<DqRule>> rules() {
        return R.ok(dataQualityService.listRules());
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