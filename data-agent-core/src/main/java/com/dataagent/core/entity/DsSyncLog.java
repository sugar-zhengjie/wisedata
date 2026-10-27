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
@ApiModel(description = "数据集同步日志")
@TableName("ds_sync_log")
public class DsSyncLog {

    @TableId(value = "id", type = IdType.AUTO)
    @ApiModelProperty(value = "主键ID")
    private Long id;

    @TableField("dataset_id")
    @ApiModelProperty(value = "数据集ID")
    private Long datasetId;

    @TableField("trigger_type")
    @ApiModelProperty(value = "触发类型")
    private String triggerType;

    @TableField("status")
    @ApiModelProperty(value = "同步状态")
    private String status;

    @TableField("rows_synced")
    @ApiModelProperty(value = "同步行数")
    private Long rowsSynced;

    @TableField("error_msg")
    @ApiModelProperty(value = "错误信息")
    private String errorMsg;

    @TableField("started_at")
    @ApiModelProperty(value = "开始时间")
    private LocalDateTime startedAt;

    @TableField("finished_at")
    @ApiModelProperty(value = "结束时间")
    private LocalDateTime finishedAt;
}
