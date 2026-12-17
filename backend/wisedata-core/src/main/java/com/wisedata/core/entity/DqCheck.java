package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("dq_check")
public class DqCheck {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long monitorId;
    private String name;
    /** 见 DqRuleCatalog */
    private String ruleType;
    private String columnName;
    /** STRONG 阻断下游，WEAK 只告警 */
    private String severity;
    private Double threshold;
    private Double minValue;
    private Double maxValue;
    private String enumValues;
    private Integer maxLagHours;
    private Boolean enabled;
    private LocalDateTime createdAt;
}
