package com.dataagent.etl.flow.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@Builder
public class PreviewResult {

    private Long jobRunId;
    private List<NodePreview> chain;

    @Data
    @Builder
    public static class NodePreview {
        private String nodeKey;
        private String nodeName;
        private List<String> columns;
        private List<Map<String, Object>> sample;
        private Long rowCount;
        private String status;
    }
}
