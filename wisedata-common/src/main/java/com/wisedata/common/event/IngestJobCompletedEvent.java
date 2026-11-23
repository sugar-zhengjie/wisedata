package com.wisedata.common.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

@Getter
public class IngestJobCompletedEvent extends ApplicationEvent {
    private final Long ingestJobId;
    private final Long volumeId;
    private final String sessionId;

    public IngestJobCompletedEvent(Object source, Long ingestJobId, Long volumeId, String sessionId) {
        super(source);
        this.ingestJobId = ingestJobId;
        this.volumeId = volumeId;
        this.sessionId = sessionId;
    }
}