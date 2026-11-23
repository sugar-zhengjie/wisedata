package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sem_entity")
public class SemEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String code;
    private String name;
    private String description;
    private String origin;
    private Double confidence;
    private Long sourceDatasetId;
    private Integer versionNo;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}