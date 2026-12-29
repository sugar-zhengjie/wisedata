package com.wisedata.server.controller;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.core.analytics.dto.DashboardFilter;
import com.wisedata.server.bi.BiDashboardService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/bi/dashboards")
@RequiredArgsConstructor
public class BiDashboardController {

    private final BiDashboardService biDashboardService;

    @GetMapping
    public R<PageResult<com.wisedata.core.entity.BiDashboard>> list(@RequestParam(defaultValue = "1") Long page,
                                                                   @RequestParam(defaultValue = "20") Long size) {
        return R.ok(biDashboardService.page(PageQuery.of(page, size)));
    }

    @GetMapping("/{id}")
    public R<BiDashboardService.DashboardView> get(@PathVariable Long id) {
        return R.ok(biDashboardService.get(id));
    }

    @PostMapping
    public R<BiDashboardService.DashboardView> save(@RequestBody SaveDashboard body) {
        return R.ok(biDashboardService.save(body.getTitle(), body.getReportIds(), body.getChartTypes(), body.getFilters(), body.getCron(), body.getTimezone()));
    }

    @PostMapping("/ai")
    public R<BiDashboardService.DashboardView> compose(@RequestBody AiDashboard body) {
        return R.ok(biDashboardService.compose(body.getDashboardId(), body.getPrompt()));
    }

    @PostMapping("/{id}/patch-ai")
    public R<BiDashboardService.DashboardView> patchAi(@PathVariable Long id, @RequestBody AiDashboard body) {
        return R.ok(biDashboardService.patchAi(id, body != null ? body.getPrompt() : null));
    }

    @PutMapping("/{id}")
    public R<BiDashboardService.DashboardView> update(@PathVariable Long id, @RequestBody SaveDashboard body) {
        return R.ok(biDashboardService.update(id, body.getTitle(), body.getReportIds(), body.getChartTypes(), body.getFilters(), body.getCron(), body.getTimezone()));
    }

    @PostMapping("/{id}/run")
    public R<BiDashboardService.DashboardView> run(@PathVariable Long id, @RequestBody(required = false) DashboardFilter filters) {
        return R.ok(biDashboardService.run(id, filters, false));
    }

    @PostMapping("/batch-delete")
    public R<Void> batchDelete(@RequestBody BatchDeleteRequest body) {
        biDashboardService.deleteBatch(body != null ? body.getIds() : null);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        biDashboardService.delete(id);
        return R.ok();
    }

    @Data
    public static class AiDashboard {
        private Long dashboardId;
        private String prompt;
    }

    @Data
    public static class BatchDeleteRequest {
        private List<Long> ids;
    }

    @Data
    public static class SaveDashboard {
        private String title;
        private List<Long> reportIds;
        private List<String> chartTypes;
        private DashboardFilter filters;
        private String cron;
        private String timezone;
    }
}
