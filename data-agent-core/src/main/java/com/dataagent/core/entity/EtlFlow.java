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
@ApiModel(description = "ETL流程")
@TableName("etl_flow")
public class EtlFlow {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("name")
    @ApiModelProperty(value = "流程名称")
    private String name;

    @TableField("version")
    @ApiModelProperty(value = "版本号")
    private Integer version;

    @TableField("output_dataset_id")
    @ApiModelProperty(value = "输出数据集ID")
    private Long outputDatasetId;

    @TableField("description")
    @ApiModelProperty(value = "流程描述")
    private String description;

    @TableField("enabled")
    @ApiModelProperty(value = "是否启用")
    private Boolean enabled;

    @TableField("created_at")
    @ApiModelProperty(value = "创建时间")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    @ApiModelProperty(value = "更新时间")
    private LocalDateTime updatedAt;
}
