package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("ingest_job")
public class IngestJob {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long volumeId;
    private Long platformJobId;
    private String status;
    private String sessionId;
    private String triggerBy;
    private String errorMsg;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private LocalDateTime createdAt;
}