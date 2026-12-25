package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("analytics_ask_event")
public class AnalyticsAskEvent {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String eventType;
    private String sessionKey;
    private String requestId;
    private String outcome;
    private Integer questionLen;
    private String questionHash;
    private String metricCode;
    private Long datasetId;
    private String degradeCode;
    private String verifiedMatch;
    private Long durationMs;
    private Integer rowCount;
    private String dslJson;
    private String provenanceJson;
    private String metaJson;
    private LocalDateTime createdAt;
}