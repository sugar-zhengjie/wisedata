package com.wisedata.harness.orchestration;

import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;

import java.util.Optional;

/**
 * 由 server 模块实现：问数建仓编排。
 */
public interface WarehouseAskBridge {

    boolean supports(String userMessage);

    Optional<AgentResponse> handle(AgentRequest request);
}