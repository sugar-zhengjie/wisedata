package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@ApiModel(description = "业务知识术语")
@TableName("biz_knowledge_term")
public class BizKnowledgeTerm {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("project_id")
    private Long projectId;

    @TableField("term")
    @ApiModelProperty(value = "术语")
    private String term;

    @TableField("definition")
    @ApiModelProperty(value = "定义")
    private String definition;

    @TableField("synonyms")
    @ApiModelProperty(value = "同义词")
    private String synonyms;

    @TableField("metric_code")
    @ApiModelProperty(value = "映射指标编码（target_type=METRIC）")
    private String metricCode;

    @TableField("target_type")
    @ApiModelProperty(value = "消解目标：METRIC | COLUMN")
    private String targetType;

    @TableField("priority")
    @ApiModelProperty(value = "匹配优先级，越大越先")
    private Integer priority;

    @TableField("dataset_id")
    @ApiModelProperty(value = "映射数据集ID")
    private Long datasetId;

    @TableField("column_name")
    @ApiModelProperty(value = "映射字段名")
    private String columnName;

    @TableField("table_name")
    @ApiModelProperty(value = "映射物理表名", notes = "可选，用于 ETL 中间表或指定物理表")
    private String tableName;

    @TableField("agent_id")
    @ApiModelProperty(value = "所属Agent ID")
    private String agentId;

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
