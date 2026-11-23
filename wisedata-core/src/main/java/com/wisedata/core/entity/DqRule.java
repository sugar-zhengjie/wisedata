package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("dq_rule")
public class DqRule {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    private String yamlBody;
    private Boolean enabled;
    private Boolean etlGate;
    private Long datasetId;
    private Long flowId;
    private String alertChannels;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}