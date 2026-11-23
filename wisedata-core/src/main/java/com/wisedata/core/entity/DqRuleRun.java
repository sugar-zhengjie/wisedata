package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("dq_rule_run")
public class DqRuleRun {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long ruleId;
    private String status;
    private Double metricValue;
    private Double threshold;
    private String detailJson;
    private Boolean blockedEtl;
    private Boolean alertSent;
    private LocalDateTime createdAt;
}