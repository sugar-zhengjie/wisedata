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
@ApiModel(description = "ETL作业运行记录")
@TableName("etl_job_run")
public class EtlJobRun {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("flow_id")
    @ApiModelProperty(value = "流程ID")
    private Long flowId;

    @TableField("run_mode")
    @ApiModelProperty(value = "运行模式", example = "FULL, PREVIEW")
    private String runMode;

    @TableField("status")
    @ApiModelProperty(value = "运行状态")
    private String status;

    @TableField("trigger_by")
    @ApiModelProperty(value = "触发者")
    private String triggerBy;

    @TableField("error_msg")
    @ApiModelProperty(value = "错误信息")
    private String errorMsg;

    @TableField("started_at")
    @ApiModelProperty(value = "开始时间")
    private LocalDateTime startedAt;

    @TableField("finished_at")
    @ApiModelProperty(value = "结束时间")
    private LocalDateTime finishedAt;

    @TableField("created_at")
    @ApiModelProperty(value = "创建时间")
    private LocalDateTime createdAt;

    @TableField("logic_graph_hash")
    @ApiModelProperty(value = "预览/运行时流程逻辑指纹，用于预览缓存命中")
    private String logicGraphHash;

    @TableField("node_logic_hashes_json")
    @ApiModelProperty(value = "各节点 nodeKey->逻辑指纹 JSON，用于增量预览复用")
    private String nodeLogicHashesJson;

    @TableField(exist = false)
    @ApiModelProperty(value = "进度节点 key（运行中或失败时由接口填充）")
    private String progressNodeKey;

    @TableField(exist = false)
    @ApiModelProperty(value = "进度节点名称")
    private String progressNodeName;

    @TableField(exist = false)
    @ApiModelProperty(value = "进度节点状态 RUNNING/FAILED 等")
    private String progressNodeStatus;

    @TableField(exist = false)
    @ApiModelProperty(value = "进度节点错误摘要")
    private String progressNodeError;
}
