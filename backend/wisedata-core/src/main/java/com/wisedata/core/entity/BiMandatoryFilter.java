package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("bi_mandatory_filter")
public class BiMandatoryFilter {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private Long datasetId;
    private String columnName;
    private String op;
    private String valueText;
    private Boolean enabled;
    private LocalDateTime createdAt;
}