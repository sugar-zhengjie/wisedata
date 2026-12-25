package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("flywheel_insight")
public class FlywheelInsight {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String insightType;
    private String refKey;
    private String title;
    private String detail;
    private String status;
    private Integer hitCount;
    private String suggestedActionJson;
    private String actionStatus;
    private LocalDateTime lastActionAt;
    private String lastError;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}