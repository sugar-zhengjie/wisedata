package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sem_model_run")
public class SemModelRun {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String runType;
    private String scopeRef;
    private String status;
    private String summaryJson;
    private String errorMsg;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private LocalDateTime createdAt;
}