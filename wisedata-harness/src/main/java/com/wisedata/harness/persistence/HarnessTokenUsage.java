package com.wisedata.harness.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("harness_token_usage")
public class HarnessTokenUsage {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long agentRunId;
    private String sessionId;
    private String principalId;
    private Long modelConfigId;
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;
    private String source;
    private LocalDateTime createdAt;
}