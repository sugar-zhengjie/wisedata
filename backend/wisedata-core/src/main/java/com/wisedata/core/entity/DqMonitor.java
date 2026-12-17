package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("dq_monitor")
public class DqMonitor {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String name;
    private Long datasetId;
    /** FULL 全表，PARTITION 按时间字段增量 */
    private String dataScope;
    private String partitionColumn;
    /** MANUAL 手动，AFTER_ETL 产出任务完成后 */
    private String triggerMode;
    private Long flowId;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
