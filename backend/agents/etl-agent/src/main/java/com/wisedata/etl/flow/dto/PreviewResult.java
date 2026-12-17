package com.wisedata.etl.flow.dto;

import com.wisedata.core.datasource.model.ColumnSchema;
import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@Builder(toBuilder = true)
public class PreviewResult {

    private Long jobRunId;
    /** true 表示未重新执行 ETL，直接读取上次预览的数仓结果 */
    private boolean cached;
    private String jobStatus;
    private String jobErrorMsg;
    private List<NodePreview> chain;

    @Data
    @Builder
    public static class NodePreview {
        private String nodeKey;
        private String nodeName;
        /** 列定义：name 为数仓物理字段，comment 为数据集列别名（展示用） */
        private List<ColumnSchema> columns;
        private List<Map<String, Object>> sample;
        private Long rowCount;
        private String status;
        private String runLog;
        private String errorLog;
    }
}
