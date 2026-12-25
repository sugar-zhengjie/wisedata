package com.wisedata.core.flywheel;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FlywheelSuggestedAction {
    private FlywheelActionType actionType;
    private String questionHash;
    private String sampleQuestion;
    private String sessionKey;
    private Long datasetId;
    private Long verifiedQueryId;
    private Long approvalId;
    private Map<String, Object> payload;
}