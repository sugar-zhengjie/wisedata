package com.wisedata.core.semantic;

import com.wisedata.core.analytics.AnalyticsExecutionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class UnityNl2SqlService {

    private final UnityOntologyService ontologyService;
    private final AnalyticsExecutionService analyticsExecutionService;

    public Map<String, Object> translate(String naturalLanguage) {
        Map<String, Object> planned = new LinkedHashMap<>(analyticsExecutionService.translateMap(naturalLanguage));
        boolean used = Boolean.TRUE.equals(planned.get("success"));
        planned.put("estimatedAccuracy", ontologyService.estimateNl2SqlAccuracy(used));
        return planned;
    }
}
