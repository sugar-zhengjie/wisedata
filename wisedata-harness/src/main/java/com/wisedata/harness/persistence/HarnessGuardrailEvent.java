package com.wisedata.harness.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("harness_guardrail_event")
public class HarnessGuardrailEvent {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String sessionId;
    private String direction;
    private String ruleId;
    private String severity;
    private String detail;
    private Boolean blocked;
    private LocalDateTime createdAt;
}