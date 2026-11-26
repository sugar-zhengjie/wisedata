package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.analytics.DatasetProfileService;
import com.wisedata.core.analytics.ReadOnlySqlExecutor;
import com.wisedata.core.analytics.SemanticSqlService;
import com.wisedata.core.datasource.model.QueryResult;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/analytics")
@RequiredArgsConstructor
public class AnalyticsToolkitController {

    private final SemanticSqlService semanticSqlService;
    private final DatasetProfileService datasetProfileService;
    private final ReadOnlySqlExecutor readOnlySqlExecutor;

    @PostMapping("/semantic-sql")
    public R<Map<String, Object>> semanticSql(@RequestBody Map<String, String> body,
                                              @RequestParam(defaultValue = "run") String mode,
                                              @RequestParam(defaultValue = "200") int limit) {
        String question = body.get("question");
        if ("translate".equalsIgnoreCase(mode)) {
            return R.ok(semanticSqlService.translate(question));
        }
        return R.ok(semanticSqlService.translateAndRun(question, limit));
    }

    @GetMapping("/datasets/{id}/describe")
    public R<Map<String, Object>> describe(@PathVariable Long id,
                                           @RequestParam(defaultValue = "200") int limit) {
        return R.ok(datasetProfileService.describe(id, limit));
    }

    @GetMapping("/datasets/{id}/pivot")
    public R<Map<String, Object>> pivot(@PathVariable Long id,
                                        @RequestParam String dimension,
                                        @RequestParam(required = false) String measure,
                                        @RequestParam(defaultValue = "500") int limit) {
        return R.ok(datasetProfileService.pivot(id, dimension, measure, limit));
    }

    @PostMapping("/sql/execute")
    public R<QueryResult> executeSql(@RequestBody Map<String, Object> body) {
        String sql = String.valueOf(body.get("sql"));
        int limit = body.get("limit") instanceof Number n ? n.intValue() : 200;
        return R.ok(readOnlySqlExecutor.execute(sql, limit));
    }
}