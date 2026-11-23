package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("dq_anomaly_profile")
public class DqAnomalyProfile {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long datasetId;
    private String schemaHash;
    private Boolean autoLearn;
    private Boolean enabled;
    private String baselineJson;
    private LocalDateTime updatedAt;
}