package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("dq_check_run")
public class DqCheckRun {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long monitorId;
    private Long checkId;
    private String status;
    private Double metricValue;
    private String detail;
    private String severity;
    private Boolean alertSent;
    private Boolean blockedEtl;
    private LocalDateTime createdAt;
}
