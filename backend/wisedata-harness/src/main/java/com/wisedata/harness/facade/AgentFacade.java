package com.wisedata.harness.facade;

import com.wisedata.common.enums.AgentType;

public interface AgentFacade {

    AgentType agentType();

  /**
   * @return true if this facade can handle the request (optional refinement)
   */
    default boolean supports(AgentRequest request) {
        return true;
    }

    AgentResponse handle(AgentRequest request);
}