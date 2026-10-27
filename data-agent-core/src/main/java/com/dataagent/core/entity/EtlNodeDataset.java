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
@ApiModel(description = "ETL节点数据集快照")
@TableName("etl_node_dataset")
public class EtlNodeDataset {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("job_run_id")
    @ApiModelProperty(value = "作业运行ID")
    private Long jobRunId;

    @TableField("node_id")
    @ApiModelProperty(value = "节点ID")
    private Long nodeId;

    @TableField("storage_key")
    @ApiModelProperty(value = "临时存储键")
    private String storageKey;

    @TableField("warehouse_table")
    @ApiModelProperty(value = "数仓物理表名", notes = "节点全量输出表，如 etl_tmp_{flowId}_r{jobRunId}_n{nodeId}")
    private String warehouseTable;

    @TableField("schema_json")
    @ApiModelProperty(value = "Schema JSON")
    private String schemaJson;

    @TableField("sample_json")
    @ApiModelProperty(value = "样本数据 JSON")
    private String sampleJson;

    @TableField("row_count")
    @ApiModelProperty(value = "行数")
    private Long rowCount;

    @TableField("created_at")
    @ApiModelProperty(value = "创建时间")
    private LocalDateTime createdAt;
}
