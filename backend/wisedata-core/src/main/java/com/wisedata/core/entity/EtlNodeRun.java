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
@ApiModel(description = "ETL节点运行记录")
@TableName("etl_node_run")
public class EtlNodeRun {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("job_run_id")
    @ApiModelProperty(value = "作业运行ID")
    private Long jobRunId;

    @TableField("node_id")
    @ApiModelProperty(value = "节点ID")
    private Long nodeId;

    @TableField("node_key")
    @ApiModelProperty(value = "节点标识")
    private String nodeKey;

    @TableField("status")
    @ApiModelProperty(value = "运行状态")
    private String status;

    @TableField("input_schema")
    @ApiModelProperty(value = "输入Schema JSON")
    private String inputSchema;

    @TableField("output_schema")
    @ApiModelProperty(value = "输出Schema JSON")
    private String outputSchema;

    @TableField("normalized_query")
    @ApiModelProperty(value = "规范化查询 JSON", notes = "Clarify/Normalize 阶段输出")
    private String normalizedQuery;

    @TableField("row_count")
    @ApiModelProperty(value = "输出行数")
    private Long rowCount;

    @TableField("error_log")
    @ApiModelProperty(value = "错误日志")
    private String errorLog;

    @TableField("run_log")
    @ApiModelProperty(value = "执行摘要", notes = "成功/跳过/复用等可读说明")
    private String runLog;

    @TableField("started_at")
    @ApiModelProperty(value = "开始时间")
    private LocalDateTime startedAt;

    @TableField("finished_at")
    @ApiModelProperty(value = "结束时间")
    private LocalDateTime finishedAt;
}
