package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("bi_report")
public class BiReport {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String sessionKey;
    /** 问数 workflow 实例 id，与 {@code workflowRunHistory} 对齐 */
    private Long workflowRunId;
    /** 会话内用户消息序号（0-based） */
    private Integer userTurnIndex;
    private String question;
    private String title;
    private String chartType;
    private String chartJson;
    private Long datasetId;
    private String queryJson;
    private String sqlText;
    private String provenanceJson;
    private String compareSqlText;
    private String narrative;
    private LocalDateTime refreshedAt;
    private String cronExpr;
    private String timezone;
    private LocalDateTime nextRunAt;
    private Long savedUserId;
    private String savedRoleCode;
    private LocalDateTime createdAt;
}
