package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("gov_approval")
public class GovApproval {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String targetType;
    private Long targetId;
    private String status;
    private String submittedBy;
    private String decidedBy;
    private String comment;
    private LocalDateTime createdAt;
    private LocalDateTime decidedAt;
}