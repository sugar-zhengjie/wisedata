package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("dq_alert_sub")
public class DqAlertSubscription {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long monitorId;
    /** TABLE_OWNER 表负责人，TASK_OWNER 产出任务负责人，CUSTOM 自定义 */
    private String subscriberRole;
    /** IN_APP EMAIL WEBHOOK WECOM */
    private String channel;
    private String target;
    private LocalDateTime createdAt;
}
