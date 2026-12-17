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
@ApiModel(description = "ETL流程节点")
@TableName("etl_flow_node")
public class EtlFlowNode {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("flow_id")
    @ApiModelProperty(value = "流程ID")
    private Long flowId;

    @TableField("node_key")
    @ApiModelProperty(value = "节点标识")
    private String nodeKey;

    @TableField("node_name")
    @ApiModelProperty(value = "节点名称")
    private String nodeName;

    @TableField("node_type")
    @ApiModelProperty(value = "节点类型", example = "FILTER_ROWS", notes = "INPUT/OUTPUT 或加工节点如 FILTER_ROWS、GROUP_AGGREGATE")
    private String nodeType;

    @TableField("position_x")
    @ApiModelProperty(value = "画布X坐标")
    private Integer positionX;

    @TableField("position_y")
    @ApiModelProperty(value = "画布Y坐标")
    private Integer positionY;

    @TableField("input_dataset_refs")
    @ApiModelProperty(value = "输入数据集引用", notes = "dataset id 或上游 node key")
    private String inputDatasetRefs;

    @TableField("prompt")
    @ApiModelProperty(value = "补充说明", notes = "可选自然语言，与 node_config_json 一并交给 Agent")
    private String prompt;

    @TableField("node_config_json")
    @ApiModelProperty(value = "结构化节点规则 JSON", notes = "筛选条件、关联键等可编辑配置")
    private String nodeConfigJson;

    @TableField("template_id")
    @ApiModelProperty(value = "节点模板ID")
    private Long templateId;

    @TableField("target_layer")
    @ApiModelProperty(value = "输出数据分层")
    private String targetLayer;

    @TableField("output_dataset_code")
    @ApiModelProperty(value = "输出数据集逻辑编码")
    private String outputDatasetCode;

    @TableField("output_dataset_id")
    @ApiModelProperty(value = "登记后的输出数据集ID")
    private Long outputDatasetId;

    @TableField("created_at")
    @ApiModelProperty(value = "创建时间")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    @ApiModelProperty(value = "更新时间")
    private LocalDateTime updatedAt;
}
