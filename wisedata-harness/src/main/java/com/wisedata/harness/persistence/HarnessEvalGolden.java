package com.wisedata.harness.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("harness_eval_golden")
public class HarnessEvalGolden {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String caseCode;
    private String agentType;
    private String userPrompt;
    private String expectedReply;
    private Double minSimilarity;
    private Boolean enabled;
    private LocalDateTime createdAt;
}