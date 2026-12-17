package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("sem_fact_dim_rel")
public class SemFactDimRel {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long factId;
    private Long dimDatasetId;
    private String joinKeysJson;
    private String roleName;
}