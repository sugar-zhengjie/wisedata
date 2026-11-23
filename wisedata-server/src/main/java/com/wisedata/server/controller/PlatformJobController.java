package com.wisedata.server.controller;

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
    public R<List<PlatformJob>> list(@RequestParam(defaultValue = "50") int limit) {
        return R.ok(platformJobService.listRecent(limit));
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