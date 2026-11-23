package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("dq_profile_run")
public class DqProfileRun {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long datasetId;
    private String mode;
    private String driftMetrics;
    private Double psi;
    private Double ks;
    private String detailJson;
    private LocalDateTime createdAt;
}