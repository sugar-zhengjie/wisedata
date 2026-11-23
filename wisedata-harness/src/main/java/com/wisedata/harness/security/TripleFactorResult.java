package com.wisedata.harness.security;

import com.wisedata.harness.facade.ConversationEvent;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class TripleFactorResult {
    private boolean allowed;
    private String message;
    private Long confirmationId;
    private List<ConversationEvent> events;

    public static TripleFactorResult pass() {
        return TripleFactorResult.builder().allowed(true).build();
    }

    public static TripleFactorResult blocked(String msg, Long id, List<ConversationEvent> events) {
        return TripleFactorResult.builder().allowed(false).message(msg).confirmationId(id).events(events).build();
    }
}