package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("cat_table_asset")
public class CatTableAsset {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String name;
    private String assetType;
    private Long datasetId;
    private String schemaJson;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}