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
@ApiModel(description = "数据集同步任务")
@TableName("ds_sync_task")
public class DsSyncTask {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("dataset_id")
    @ApiModelProperty(value = "数据集ID")
    private Long datasetId;

    @TableField("trigger_type")
    @ApiModelProperty(value = "触发类型", example = "MANUAL")
    private String triggerType;

    @TableField("cron_expr")
    @ApiModelProperty(value = "Cron表达式")
    private String cronExpr;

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
