package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sem_graph_edge")
public class SemGraphEdge {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String fromType;
    private Long fromId;
    private String toType;
    private Long toId;
    private String relation;
    private String source;
    private LocalDateTime createdAt;
}