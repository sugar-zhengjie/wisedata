package com.wisedata.core.analytics;

import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.semantic.UnityNl2SqlService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SemanticSqlService {

    private final UnityNl2SqlService unityNl2SqlService;
    private final ReadOnlySqlExecutor readOnlySqlExecutor;

    public Map<String, Object> translate(String naturalLanguage) {
        return unityNl2SqlService.translate(naturalLanguage);
    }

    public Map<String, Object> translateAndRun(String naturalLanguage, Integer limit) {
        Map<String, Object> translation = unityNl2SqlService.translate(naturalLanguage);
        Map<String, Object> out = new LinkedHashMap<>(translation);
        if (!Boolean.TRUE.equals(translation.get("success"))) {
            out.put("executed", false);
            return out;
        }
        Object sql = translation.get("sql");
        if (sql == null) {
            out.put("executed", false);
            out.put("message", "no sql generated");
            return out;
        }
        try {
            QueryResult result = readOnlySqlExecutor.execute(sql.toString(), limit);
            out.put("executed", true);
            out.put("rowCount", result.getRows() != null ? result.getRows().size() : 0);
            out.put("result", result);
        } catch (Exception e) {
            out.put("executed", false);
            out.put("executionError", e.getMessage());
        }
        return out;
    }
}