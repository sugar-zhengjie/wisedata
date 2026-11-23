package com.wisedata.harness.trace;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("harness_trace_span")
public class HarnessTraceSpan {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String sessionId;
    private String agentType;
    private String toolName;
    private Long durationMs;
    private LocalDateTime createdAt;
}