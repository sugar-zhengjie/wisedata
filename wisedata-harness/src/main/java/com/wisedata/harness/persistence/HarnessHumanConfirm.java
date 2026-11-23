package com.wisedata.harness.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("harness_human_confirm")
public class HarnessHumanConfirm {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String sessionId;
    private String principalId;
    private String riskSummary;
    private String payloadJson;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime decidedAt;
}