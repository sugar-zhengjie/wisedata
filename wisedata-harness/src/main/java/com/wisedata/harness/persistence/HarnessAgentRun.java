package com.wisedata.harness.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("harness_agent_run")
public class HarnessAgentRun {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String sessionId;
    private String principalId;
    private String agentType;
    private Double intentConfidence;
    private Boolean success;
    private String inputGuardrail;
    private String outputGuardrail;
    private Integer promptTokens;
    private Integer completionTokens;
    private String errorMsg;
    private Long durationMs;
    private LocalDateTime createdAt;
}