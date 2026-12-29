package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sem_metric")
public class SemMetric {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String code;
    private String name;
    private String formula;
    private String metricType;
    private String aggFn;
    private Long baseMetricId;
    private String timePeriod;
    private String modifierJson;
    private String preferredGrain;
    private String unitCode;
    private Long domainId;
    private Long businessProcessId;
    private String description;
    private String origin;
    private Double confidence;
    private Long sourceDatasetId;
    private Long derivedDatasetId;
    private String expressionKind;
    private String expressionJson;
    private Integer versionNo;
    private String status;
    private LocalDateTime createdAt;
}