package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sem_derived_dataset")
public class SemDerivedDataset {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String code;
    private String name;
    private String definitionKind;
    private String definitionJson;
    private String sourceRefsJson;
    private Long materializedDatasetId;
    private Long derivedDatasetId;
    private String origin;
    private String description;
    private Double confidence;
    private Integer versionNo;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}