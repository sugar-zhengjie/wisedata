package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("platform_job")
public class PlatformJob {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String jobType;
    private String status;
    private String refType;
    private Long refId;
    private String sessionId;
    private Long parentJobId;
    private String errorMsg;
    private String triggerBy;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private LocalDateTime createdAt;
}