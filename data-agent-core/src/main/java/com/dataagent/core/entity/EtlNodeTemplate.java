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
@ApiModel(description = "ETL节点模板")
@TableName("etl_node_template")
public class EtlNodeTemplate {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("name")
    @ApiModelProperty(value = "模板名称")
    private String name;

    @TableField("transform_type")
    @ApiModelProperty(value = "变换类型")
    private String transformType;

    @TableField("fixed_prompt_template")
    @ApiModelProperty(value = "固定提示词模板")
    private String fixedPromptTemplate;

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
