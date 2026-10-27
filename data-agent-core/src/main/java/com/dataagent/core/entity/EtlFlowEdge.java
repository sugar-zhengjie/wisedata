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
@ApiModel(description = "ETL流程边")
@TableName("etl_flow_edge")
public class EtlFlowEdge {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("flow_id")
    @ApiModelProperty(value = "流程ID")
    private Long flowId;

    @TableField("from_node_key")
    @ApiModelProperty(value = "源节点标识")
    private String fromNodeKey;

    @TableField("to_node_key")
    @ApiModelProperty(value = "目标节点标识")
    private String toNodeKey;

    @TableField("created_at")
    @ApiModelProperty(value = "创建时间")
    private LocalDateTime createdAt;
}
