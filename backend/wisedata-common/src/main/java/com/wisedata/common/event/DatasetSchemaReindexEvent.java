package com.wisedata.common.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * 数据集列设计变更后的 Schema 向量重建（异步，避免阻塞 ETL / 审批等主路径）。
 */
@Getter
public class DatasetSchemaReindexEvent extends ApplicationEvent {

    private final Long datasetId;
    private final Long projectId;
    /** 变更前列指纹，null 表示新建数据集需索引 */
    private final String columnsFingerprintBefore;

    public DatasetSchemaReindexEvent(Object source, Long datasetId, Long projectId,
                                     String columnsFingerprintBefore) {
        super(source);
        this.datasetId = datasetId;
        this.projectId = projectId;
        this.columnsFingerprintBefore = columnsFingerprintBefore;
    }
}