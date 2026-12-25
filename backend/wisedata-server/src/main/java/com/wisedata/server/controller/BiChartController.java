package com.wisedata.server.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.core.analytics.AnalyticsExecutionService;
import com.wisedata.core.analytics.BiReportStore;
import com.wisedata.core.analytics.VerifiedQueryService;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.server.bi.BiChartCard;
import com.wisedata.server.bi.BiChartService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/bi")
@RequiredArgsConstructor
public class BiChartController {

    private final BiChartService biChartService;
    private final BiReportStore biReportStore;
    private final AnalyticsExecutionService analyticsExecutionService;
    private final VerifiedQueryService verifiedQueryService;
    private final ObjectMapper objectMapper;

    @GetMapping("/charts")
    public R<PageResult<BiChartCard>> charts(@RequestParam(defaultValue = "1") Long page,
                                             @RequestParam(defaultValue = "20") Long size) {
        return R.ok(biChartService.pageRecent(PageQuery.of(page, size)));
    }

    @DeleteMapping("/reports/{id}")
    public R<Void> delete(@PathVariable Long id) {
        biChartService.deleteReport(id);
        return R.ok();
    }

    @PostMapping("/reports/{id}/refresh")
    public R<AnalyticsExecution> refresh(@PathVariable Long id) {
        return R.ok(biReportStore.refresh(id, true));
    }

    @PostMapping("/reports/{id}/drill")
    public R<AnalyticsExecution> drill(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return R.ok(biReportStore.drill(id, body.get("column"), body.get("value")));
    }

    @PostMapping("/reports/{id}/schedule")
    public R<Void> schedule(@PathVariable Long id, @RequestBody Map<String, String> body) {
        biReportStore.updateSchedule(id, body.get("cron"), body.get("timezone"));
        return R.ok();
    }

    @GetMapping("/reports/{id}/export")
    public ResponseEntity<byte[]> export(@PathVariable Long id) {
        byte[] body = biReportStore.exportXlsx(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=bi-report-" + id + ".xlsx")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }

    @PostMapping("/query/run")
    public R<AnalyticsExecution> run(@RequestBody AnalyticsQuery query) {
        return R.ok(analyticsExecutionService.execute(query, true));
    }

    @PostMapping("/verified")
    public R<com.wisedata.core.entity.BiVerifiedQuery> verified(@RequestBody Map<String, Object> body) {
        String question = body.get("question") == null ? null : String.valueOf(body.get("question"));
        AnalyticsQuery query = objectMapper.convertValue(body.get("query"), AnalyticsQuery.class);
        return R.ok(verifiedQueryService.save(question, query));
    }
}
