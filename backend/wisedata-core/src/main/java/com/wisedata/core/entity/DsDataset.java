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
@ApiModel(description = "数据集")
@TableName("ds_dataset")
public class DsDataset {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("project_id")
    @ApiModelProperty(value = "所属项目ID")
    private Long projectId;

    @TableField("code")
    @ApiModelProperty(value = "数据集编码")
    private String code;

    @TableField("name")
    @ApiModelProperty(value = "数据集名称")
    private String name;

    @TableField("layer")
    @ApiModelProperty(value = "数据分层", example = "ODS")
    private String layer;

    @TableField("datasource_id")
    @ApiModelProperty(value = "关联数据源ID", notes = "外部源库，用于 ODS 同步")
    private Long datasourceId;

    @TableField("source_ref")
    @ApiModelProperty(value = "源表名", notes = "ODS 同步时的外部源表")
    private String sourceRef;

    @TableField("storage_type")
    @ApiModelProperty(value = "存储类型", example = "WAREHOUSE_TABLE, FILE_IMPORT")
    private String storageType;

    @TableField("storage_ref")
    @ApiModelProperty(value = "数仓物理表名", notes = "规则：{layer}_{code}，如 ods_order")
    private String storageRef;

    @TableField("schema_json")
    @ApiModelProperty(value = "Schema JSON")
    private String schemaJson;

    @TableField("row_count")
    @ApiModelProperty(value = "行数")
    private Long rowCount;

    @TableField("domain_id")
    private Long domainId;

    @TableField("business_process_id")
    private Long businessProcessId;

    @TableField("remark")
    @ApiModelProperty(value = "备注")
    private String remark;

    @TableField("created_at")
    @ApiModelProperty(value = "创建时间")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    @ApiModelProperty(value = "更新时间")
    private LocalDateTime updatedAt;
}
