package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("cat_lineage_edge")
public class CatLineageEdge {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String fromRef;
    private String toRef;
    private String edgeType;
    private LocalDateTime createdAt;
}