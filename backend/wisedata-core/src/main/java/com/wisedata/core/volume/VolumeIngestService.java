package com.wisedata.core.volume;

import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.common.enums.PlatformJobType;
import com.wisedata.core.catalog.VolumeCatalogService;
import com.wisedata.core.entity.CatVolume;
import com.wisedata.core.entity.IngestJob;
import com.wisedata.core.entity.VolumeArtifact;
import com.wisedata.core.mapper.IngestJobMapper;
import com.wisedata.core.mapper.VolumeArtifactMapper;
import com.wisedata.core.platform.PlatformJobService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class VolumeIngestService {

    private final IngestJobMapper ingestJobMapper;
    private final VolumeArtifactMapper artifactMapper;
    private final PlatformJobService platformJobService;
    private final VolumeCatalogService volumeCatalogService;
    private final VolumeIngestWorker volumeIngestWorker;

    public IngestJob submitIngest(Long volumeId, String sessionId, String triggerBy) {
        CatVolume volume = volumeCatalogService.require(volumeId);
        volumeCatalogService.scanVolumeObjects(volumeId);
        var platformJob = platformJobService.create(PlatformJobType.VOLUME_INGEST, "ingest_job", null,
                sessionId, triggerBy, volume.getProjectId());
        IngestJob job = new IngestJob();
        job.setVolumeId(volumeId);
        job.setPlatformJobId(platformJob.getId());
        job.setStatus(JobRunStatus.PENDING.name());
        job.setSessionId(sessionId);
        job.setTriggerBy(triggerBy);
        job.setCreatedAt(LocalDateTime.now());
        ingestJobMapper.insert(job);
        platformJobService.updateRef(platformJob.getId(), "ingest_job", job.getId());
        platformJobService.markRunning(platformJob.getId());
        volumeIngestWorker.run(job.getId());
        return job;
    }

    public List<IngestJob> listJobs(Long volumeId) {
        var q = new LambdaQueryWrapper<IngestJob>().orderByDesc(IngestJob::getId);
        if (volumeId != null) {
            volumeCatalogService.require(volumeId);
            q.eq(IngestJob::getVolumeId, volumeId);
        } else {
            var volumeIds = volumeCatalogService.listVolumes().stream().map(CatVolume::getId).toList();
            if (volumeIds.isEmpty()) {
                return List.of();
            }
            q.in(IngestJob::getVolumeId, volumeIds);
        }
        return ingestJobMapper.selectList(q);
    }

    public PageResult<IngestJob> pageJobs(Long volumeId, PageQuery query) {
        var q = new LambdaQueryWrapper<IngestJob>().orderByDesc(IngestJob::getId);
        if (volumeId != null) {
            volumeCatalogService.require(volumeId);
            q.eq(IngestJob::getVolumeId, volumeId);
        } else {
            var volumeIds = volumeCatalogService.listVolumes().stream().map(CatVolume::getId).toList();
            if (volumeIds.isEmpty()) {
                return PageResult.of(0, query.page(), query.size(), List.of());
            }
            q.in(IngestJob::getVolumeId, volumeIds);
        }
        return MapperPage.select(ingestJobMapper, q, query);
    }

    public IngestJob get(Long id) {
        return ingestJobMapper.selectById(id);
    }

    public List<VolumeArtifact> searchArtifacts(Long volumeId, String query, int limit) {
        var q = new LambdaQueryWrapper<VolumeArtifact>()
                .eq(VolumeArtifact::getVolumeId, volumeId)
                .like(query != null && !query.isBlank(), VolumeArtifact::getPayloadJson, query)
                .last("LIMIT " + Math.min(limit, 50));
        return artifactMapper.selectList(q);
    }
}