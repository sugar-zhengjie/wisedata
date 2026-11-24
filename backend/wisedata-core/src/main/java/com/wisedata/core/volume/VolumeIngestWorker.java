package com.wisedata.core.volume;

import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.common.event.IngestJobCompletedEvent;
import com.wisedata.core.catalog.VolumeCatalogService;
import com.wisedata.core.entity.CatVolume;
import com.wisedata.core.entity.CatVolumeObject;
import com.wisedata.core.entity.IngestJob;
import com.wisedata.core.entity.VolumeArtifact;
import com.wisedata.core.mapper.IngestJobMapper;
import com.wisedata.core.mapper.VolumeArtifactMapper;
import com.wisedata.core.platform.PlatformJobService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class VolumeIngestWorker {

    private final IngestJobMapper ingestJobMapper;
    private final VolumeArtifactMapper artifactMapper;
    private final PlatformJobService platformJobService;
    private final VolumeCatalogService volumeCatalogService;
    private final VolumeProcessorRegistry processorRegistry;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;

    @Async("volumeIngestExecutor")
    public void run(Long ingestJobId) {
        IngestJob job = ingestJobMapper.selectById(ingestJobId);
        if (job == null) {
            return;
        }
        job.setStatus(JobRunStatus.RUNNING.name());
        job.setStartedAt(LocalDateTime.now());
        ingestJobMapper.updateById(job);
        try {
            CatVolume vol = volumeCatalogService.require(job.getVolumeId());
            Path root = Path.of(vol.getStorageUri());
            List<CatVolumeObject> objects = volumeCatalogService.listObjects(job.getVolumeId());
            IngestProcessContext ctx = IngestProcessContext.builder()
                    .volumeId(job.getVolumeId())
                    .ingestJobId(job.getId())
                    .volumeRoot(root)
                    .build();
            for (CatVolumeObject obj : objects) {
                Path file = root.resolve(obj.getRelativePath());
                VolumeProcessor processor = processorRegistry.resolve(obj.getContentType(), obj.getRelativePath());
                for (VolumeProcessChunk chunk : processor.process(file, obj, ctx)) {
                    VolumeArtifact artifact = new VolumeArtifact();
                    artifact.setVolumeId(job.getVolumeId());
                    artifact.setIngestJobId(job.getId());
                    artifact.setArtifactType(chunk.getArtifactType());
                    artifact.setRefKey(chunk.getChunkKey());
                    try {
                        artifact.setPayloadJson(objectMapper.writeValueAsString(
                                java.util.Map.of("text", chunk.getText(), "meta", chunk.getPayloadJson())));
                    } catch (Exception e) {
                        artifact.setPayloadJson("{\"text\":\"" + chunk.getText().replace("\"", "'") + "\"}");
                    }
                    artifact.setCreatedAt(LocalDateTime.now());
                    artifactMapper.insert(artifact);
                }
            }
            job.setStatus(JobRunStatus.SUCCESS.name());
            job.setFinishedAt(LocalDateTime.now());
            ingestJobMapper.updateById(job);
            platformJobService.markFinished(job.getPlatformJobId(), JobRunStatus.SUCCESS, null);
            eventPublisher.publishEvent(new IngestJobCompletedEvent(this, job.getId(), job.getVolumeId(), job.getSessionId()));
        } catch (Exception e) {
            log.error("ingest job {} failed", ingestJobId, e);
            job.setStatus(JobRunStatus.FAILED.name());
            job.setErrorMsg(e.getMessage());
            job.setFinishedAt(LocalDateTime.now());
            ingestJobMapper.updateById(job);
            platformJobService.markFinished(job.getPlatformJobId(), JobRunStatus.FAILED, e.getMessage());
        }
    }
}