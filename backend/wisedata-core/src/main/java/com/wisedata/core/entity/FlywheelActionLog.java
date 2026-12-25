package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("flywheel_action_log")
public class FlywheelActionLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private Long insightId;
    private String actionType;
    private String requestJson;
    private String responseSummary;
    private String triggerBy;
    private LocalDateTime createdAt;
}