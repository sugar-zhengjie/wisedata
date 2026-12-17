package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sem_fact")
public class SemFact {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private Long factDatasetId;
    private String grainDescription;
    private LocalDateTime createdAt;
}