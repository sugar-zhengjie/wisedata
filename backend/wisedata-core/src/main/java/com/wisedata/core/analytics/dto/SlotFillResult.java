package com.wisedata.core.analytics.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class SlotFillResult {
    private boolean clarify;
    private boolean markVerified;
    private boolean locked;
    private String message;
    private List<String> candidates = new ArrayList<>();
    private AnalyticsQuery query;
    private String verifiedMatch = "none";
    private java.util.List<AnalyticsProvenance.TermHit> termHits = new ArrayList<>();
    private java.util.List<String> schemaCandidatesUsed = new ArrayList<>();

    public static SlotFillResult ready(AnalyticsQuery query) {
        SlotFillResult result = new SlotFillResult();
        result.query = query;
        return result;
    }

    public static SlotFillResult clarify(String message, List<String> candidates) {
        SlotFillResult result = new SlotFillResult();
        result.clarify = true;
        result.message = message;
        if (candidates != null) {
            result.candidates = candidates;
        }
        return result;
    }
}
