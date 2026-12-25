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
@ApiModel(description = "ETL流程")
@TableName("etl_flow")
public class EtlFlow {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("project_id")
    @ApiModelProperty(value = "所属项目ID")
    private Long projectId;

    @TableField("status")
    @ApiModelProperty(value = "流程状态", example = "DRAFT, APPROVED")
    private String status;

    @TableField("submitted_by")
    private String submittedBy;

    @TableField("approved_by")
    private String approvedBy;

    @TableField("approved_at")
    private LocalDateTime approvedAt;

    @TableField("logic_graph_hash")
    private String logicGraphHash;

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

    @TableField("source_session_key")
    @ApiModelProperty(value = "问数规划来源会话 Key")
    private String sourceSessionKey;

    @TableField("chat_session_key")
    @ApiModelProperty(value = "ETL 流程 AI 对话会话 Key")
    private String chatSessionKey;

    @TableField("last_planning_message")
    @ApiModelProperty(value = "最近一次 AI 清洗规划输入")
    private String lastPlanningMessage;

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
