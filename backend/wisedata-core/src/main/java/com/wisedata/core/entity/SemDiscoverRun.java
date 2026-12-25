package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sem_discover_run")
public class SemDiscoverRun {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String sourceType;
    private Long sourceId;
    private String triggeredBy;
    private Integer metricsCreated;
    private Integer dimensionsCreated;
    private Integer bindingsCreated;
    private String summaryJson;
    private LocalDateTime createdAt;
}