package com.wisedata.etl.facade;

import com.wisedata.common.enums.AgentType;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.etl.flow.FlowService;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.llm.AgentLlmSupport;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class EtlAgentFacade implements AgentFacade {

    private final FlowService flowService;
    private final HarnessSessionService sessionService;
    private final AgentLlmSupport agentLlmSupport;

    @Override
    public AgentType agentType() {
        return AgentType.ETL;
    }

    @Override
    public AgentResponse handle(AgentRequest request) {
        var flows = flowService.listFlows();
        Object slotFlow = sessionService.getSlots(request.getSessionId()).get("activeFlowId");
        Long flowId = slotFlow instanceof Number n ? n.longValue() : null;
        if (flowId == null && !flows.isEmpty()) {
            flowId = flows.getFirst().getId();
        }
        final Long resolvedFlowId = flowId;
        StringBuilder sb = new StringBuilder("ETL Agent：平台共有 ").append(flows.size()).append(" 条流程。");
        if (resolvedFlowId != null) {
            EtlFlow flow = flows.stream().filter(f -> f.getId().equals(resolvedFlowId)).findFirst().orElse(null);
            if (flow != null) {
                sb.append(" 当前上下文流程: ").append(flow.getName()).append("(#").append(flow.getId()).append(")");
            }
            sessionService.mergeSlots(request.getSessionId(), Map.of("activeFlowId", resolvedFlowId));
        }
        sb.append(" 在 ETL 流程页可运行全量/预览作业。");
        String llm = agentLlmSupport.tryLlmReply(request, "ETL 数据工程");
        String reply = llm != null && !llm.isBlank() ? llm + "\n\n" + sb : sb.toString();
        return AgentResponse.builder()
                .replyText(reply)
                .agentUsed(AgentType.ETL)
                .uiHints(Map.of("link", "/etl/flows"))
                .build();
    }
}