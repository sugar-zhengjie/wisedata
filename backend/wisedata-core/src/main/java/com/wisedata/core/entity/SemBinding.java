package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("sem_binding")
public class SemBinding {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String logicalType;
    private Long logicalId;
    private Long datasetId;
    private String columnName;
    private Long volumeId;
    private Long artifactId;
    private String status;
    private String origin;
    private Double confidence;
    private Integer versionNo;
}