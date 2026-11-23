package com.wisedata.harness.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("harness_agent_memory")
public class HarnessAgentMemory {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String principalId;
    private String memoryKey;
    private String memoryValue;
    private String sourceSession;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}