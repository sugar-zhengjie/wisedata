package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sem_metric_dependency")
public class SemMetricDependency {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private Long metricId;
    private Long dependsOnMetricId;
    private String dependsOnMetricCode;
    private String dependencyRole;
    private Double weight;
    private LocalDateTime createdAt;
}