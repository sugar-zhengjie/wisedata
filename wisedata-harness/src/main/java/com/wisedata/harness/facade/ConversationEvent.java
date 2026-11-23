package com.wisedata.harness.facade;

import lombok.Builder;
import lombok.Data;

import java.util.Map;

@Data
@Builder
public class ConversationEvent {
    private String type;
    private Map<String, Object> payload;
}