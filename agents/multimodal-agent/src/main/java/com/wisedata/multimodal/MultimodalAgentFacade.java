package com.wisedata.multimodal;

import com.wisedata.common.enums.AgentType;
import com.wisedata.core.volume.VolumeIngestService;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.llm.AgentLlmSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MultimodalAgentFacade implements AgentFacade {

    private final VolumeIngestService volumeIngestService;
    private final AgentLlmSupport agentLlmSupport;

    @Override
    public AgentType agentType() {
        return AgentType.MULTIMODAL;
    }

    @Override
    public AgentResponse handle(AgentRequest request) {
        String msg = request.getUserMessage() != null ? request.getUserMessage().toLowerCase() : "";
        if (msg.contains("失败") || msg.contains("error")) {
            return AgentResponse.builder()
                    .replyText("请提供 ingestJobId 以查看失败详情（REST /api/catalog/ingest/{id}）。")
                    .agentUsed(AgentType.MULTIMODAL)
                    .build();
        }
        String rule = "多模态摄取 Worker 支持 Word/Excel/JSON/CSV；解析在后台异步执行，请勿在对话中同步等待大文件。";
        String llm = agentLlmSupport.tryLlmReply(request, "多模态摄取");
        String reply = llm != null && !llm.isBlank() ? llm + "\n\n" + rule : rule;
        return AgentResponse.builder()
                .replyText(reply)
                .agentUsed(AgentType.MULTIMODAL)
                .build();
    }
}