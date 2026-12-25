package com.wisedata.common.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/** Harness 编排：问数成功后请求 ETL 入仓（替代 server 直调 FlowService）。 */
@Getter
public class WarehouseEtlRequestedEvent extends ApplicationEvent {

    private final String sessionKey;
    private final String question;
    private final Long exploreDatasetId;

    public WarehouseEtlRequestedEvent(Object source, String sessionKey, String question, Long exploreDatasetId) {
        super(source);
        this.sessionKey = sessionKey;
        this.question = question;
        this.exploreDatasetId = exploreDatasetId;
    }
}