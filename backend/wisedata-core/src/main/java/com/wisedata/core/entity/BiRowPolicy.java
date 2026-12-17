package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("bi_row_policy")
public class BiRowPolicy {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private Long datasetId;
    private String roleCode;
    private String columnName;
    private String op;
    private String valueText;
    private LocalDateTime createdAt;
}
