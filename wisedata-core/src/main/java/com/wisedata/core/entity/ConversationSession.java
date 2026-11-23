package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("conversation_session")
public class ConversationSession {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String sessionKey;
    private String triggerBy;
    private String slotsJson;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}