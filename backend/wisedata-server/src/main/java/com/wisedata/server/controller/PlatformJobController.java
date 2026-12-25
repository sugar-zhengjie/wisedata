package com.wisedata.server.controller;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.core.entity.PlatformJob;
import com.wisedata.core.platform.PlatformJobService;
import com.wisedata.etl.flow.FlowService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/platform/jobs")
@RequiredArgsConstructor
public class PlatformJobController {

    private final PlatformJobService platformJobService;
    private final FlowService flowService;

    @GetMapping
    public R<PageResult<PlatformJob>> list(@RequestParam(defaultValue = "1") Long page,
                                           @RequestParam(defaultValue = "20") Long size) {
        return R.ok(platformJobService.page(PageQuery.of(page, size)));
    }

    @GetMapping("/{id}")
    public R<PlatformJob> get(@PathVariable Long id) {
        return R.ok(platformJobService.get(id));
    }

    @PostMapping("/etl/{runId}/cancel")
    public R<Void> cancelEtl(@PathVariable Long runId) {
        flowService.cancelJob(runId);
        return R.ok();
    }
}