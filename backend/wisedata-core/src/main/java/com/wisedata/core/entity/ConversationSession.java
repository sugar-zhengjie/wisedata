package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("conversation_session")
public class ConversationSession {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String sessionKey;
    private String triggerBy;
    /** 会话名称（侧栏与顶栏展示） */
    private String title;
    @TableField("slots_json")
    private String slotsJson;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}