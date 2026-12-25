package com.wisedata.catalog;

import com.wisedata.common.enums.AgentType;
import com.wisedata.common.enums.PlatformJobType;
import com.wisedata.core.catalog.VolumeCatalogService;
import com.wisedata.core.catalog.dto.VolumeRequest;
import com.wisedata.core.volume.VolumeIngestService;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.facade.PlatformJobRef;
import com.wisedata.harness.llm.AgentLlmSupport;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class CatalogAgentFacade implements AgentFacade {

    private final VolumeCatalogService volumeCatalogService;
    private final VolumeIngestService volumeIngestService;
    private final HarnessSessionService sessionService;
    private final AgentLlmSupport agentLlmSupport;
    private final CatalogCommandHandler catalogCommandHandler;

    @Override
    public AgentType agentType() {
        return AgentType.CATALOG;
    }

    @Override
    public AgentResponse handle(AgentRequest request) {
        var commandHandled = catalogCommandHandler.tryHandle(request);
        if (commandHandled.isPresent()) {
            return commandHandled.get();
        }
        String msg = request.getUserMessage() != null ? request.getUserMessage() : "";
        if (msg.contains("摄取") || msg.toLowerCase().contains("ingest")) {
            Long volumeId = parseLong(msg, "volumeId");
            if (volumeId == null) {
                Object slot = sessionService.getSlots(request.getSessionId()).get("activeVolumeId");
                if (slot instanceof Number n) {
                    volumeId = n.longValue();
                }
            }
            if (volumeId == null) {
                var volumes = volumeCatalogService.listVolumes();
                if (!volumes.isEmpty()) {
                    volumeId = volumes.getFirst().getId();
                }
            }
            if (volumeId == null) {
                return AgentResponse.builder()
                        .replyText("请先创建 Volume 或提供 volumeId。")
                        .agentUsed(AgentType.CATALOG)
                        .build();
            }
            var job = volumeIngestService.submitIngest(volumeId, request.getSessionId(), request.getTriggerBy());
            sessionService.mergeSlots(request.getSessionId(), Map.of("activeVolumeId", volumeId));
            return AgentResponse.builder()
                    .replyText("已提交 Volume 摄取作业 #" + job.getId())
                    .agentUsed(AgentType.CATALOG)
                    .platformJobRefs(List.of(PlatformJobRef.builder()
                            .platformJobId(job.getPlatformJobId())
                            .jobType(PlatformJobType.VOLUME_INGEST)
                            .refType("ingest_job")
                            .refId(job.getId())
                            .status(job.getStatus())
                            .build()))
                    .events(List.of(ConversationEvent.builder()
                            .type("job_started")
                            .payload(Map.of("ingestJobId", job.getId(), "volumeId", volumeId))
                            .build()))
                    .build();
        }
        String rule = "Catalog Agent：当前支持 Volume 列表与摄取触发。已登记 Volume 数: "
                + volumeCatalogService.listVolumes().size();
        String llm = agentLlmSupport.tryLlmReply(request, "数据目录");
        String reply = llm != null && !llm.isBlank() ? llm + "\n\n" + rule : rule;
        return AgentResponse.builder()
                .replyText(reply)
                .agentUsed(AgentType.CATALOG)
                .uiHints(Map.of("link", "/catalog/volumes"))
                .build();
    }

    private Long parseLong(String msg, String key) {
        Pattern p = Pattern.compile(key + "\\s*[=:]?\\s*(\\d+)");
        Matcher m = p.matcher(msg);
        if (m.find()) {
            return Long.parseLong(m.group(1));
        }
        return null;
    }
}