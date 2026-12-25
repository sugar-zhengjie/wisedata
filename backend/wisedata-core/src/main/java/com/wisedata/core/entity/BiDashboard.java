package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("bi_dashboard")
public class BiDashboard {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String sessionKey;
    private Long workflowRunId;
    private Integer userTurnIndex;
    private String title;
    private String filtersJson;
    private String cronExpr;
    private String timezone;
    private LocalDateTime nextRunAt;
    private LocalDateTime createdAt;
    @TableField(exist = false)
    private Integer itemCount;
}
