package com.wisedata.catalog;

import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.agent.AgentCommandTypes;
import com.wisedata.common.enums.AgentType;
import com.wisedata.common.enums.PlatformJobType;
import com.wisedata.core.analytics.FlywheelEventRecorder;
import com.wisedata.core.volume.VolumeIngestService;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.facade.PlatformJobRef;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class CatalogCommandHandler {

    private final VolumeIngestService volumeIngestService;
    private final HarnessSessionService sessionService;
    private final FlywheelEventRecorder flywheelEventRecorder;

    public Optional<AgentResponse> tryHandle(AgentRequest request) {
        if (request.getCommands() == null || request.getCommands().isEmpty()) {
            return Optional.empty();
        }
        for (AgentCommand command : request.getCommands()) {
            if (command.getTargetAgent() != null && command.getTargetAgent() != AgentType.CATALOG) {
                continue;
            }
            if (AgentCommandTypes.CATALOG_INGEST_VOLUME.equals(command.getCommandType())) {
                return Optional.of(handleIngest(command, request));
            }
        }
        return Optional.empty();
    }

    private AgentResponse handleIngest(AgentCommand command, AgentRequest request) {
        Map<String, Object> payload = command.getPayload() == null ? Map.of() : command.getPayload();
        Object raw = payload.get("volumeId");
        if (!(raw instanceof Number n)) {
            return AgentResponse.builder()
                    .replyText("catalog.ingest_volume 缺少 volumeId")
                    .agentUsed(AgentType.CATALOG)
                    .build();
        }
        long volumeId = n.longValue();
        var job = volumeIngestService.submitIngest(volumeId, request.getSessionId(), request.getTriggerBy());
        flywheelEventRecorder.recordIngestLifecycle(request.getSessionId(), "submit",
                Map.of("ingestJobId", job.getId(), "volumeId", volumeId));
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
}