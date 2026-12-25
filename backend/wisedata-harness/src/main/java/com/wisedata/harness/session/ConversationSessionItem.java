package com.wisedata.harness.session;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ConversationSessionItem {
    private String sessionKey;
    private String title;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private int messageCount;
}
