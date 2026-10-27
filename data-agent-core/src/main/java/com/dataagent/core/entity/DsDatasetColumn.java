package com.dataagent.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@ApiModel(description = "数据集列定义")
@TableName("ds_dataset_column")
public class DsDatasetColumn {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("dataset_id")
    @ApiModelProperty(value = "数据集ID")
    private Long datasetId;

    @TableField("column_name")
    @ApiModelProperty(value = "物理列名（数仓字段）")
    private String columnName;

    @TableField("column_alias")
    @ApiModelProperty(value = "列别名（导入/展示名称）")
    private String columnAlias;

    @TableField("column_type")
    @ApiModelProperty(value = "列类型")
    private String columnType;

    @TableField("nullable_flag")
    @ApiModelProperty(value = "是否可空")
    private Boolean nullableFlag;

    @TableField("column_comment")
    @ApiModelProperty(value = "列注释")
    private String columnComment;

    @TableField("ordinal_pos")
    @ApiModelProperty(value = "列序号")
    private Integer ordinalPos;

    @TableField("created_at")
    @ApiModelProperty(value = "创建时间")
    private LocalDateTime createdAt;
}
