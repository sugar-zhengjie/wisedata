package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("flywheel_golden_run")
public class FlywheelGoldenRun {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private Long approvalId;
    private Long platformJobId;
    private String triggerBy;
    private Integer totalCases;
    private Integer passedCases;
    private Double passRate;
    private String detailJson;
    private LocalDateTime createdAt;
}