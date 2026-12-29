package com.wisedata.core.semantic;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.MetricType;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.AskSemanticCatalogMaintainer;
import com.wisedata.core.config.GovernanceProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.GovApproval;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemDimension;
import com.wisedata.core.entity.SemEntity;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.GovApprovalMapper;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.mapper.SemDimensionMapper;
import com.wisedata.core.mapper.SemEntityMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import com.wisedata.common.event.GovApprovalCreatedEvent;
import com.wisedata.core.project.ProjectResourceGuard;
import com.wisedata.core.semantic.osi.MetricDependencyService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class SemanticService {

    private final SemEntityMapper entityMapper;
    private final SemMetricMapper metricMapper;
    private final SemDimensionMapper dimensionMapper;
    private final GovApprovalMapper approvalMapper;
    private final SemBindingMapper bindingMapper;
    private final MetricModelValidator metricModelValidator;
    private final MetricSourceEligibilityService sourceEligibilityService;
    private final GovernanceProperties governanceProperties;
    private final MetricLineageRecorder metricLineageRecorder;
    private final DatasetService datasetService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final MetricDependencyService metricDependencyService;

    public List<SemMetric> listMetrics(String status) {
        var q = new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(SemMetric::getId);
        if (status != null && !status.isBlank()) {
            q.eq(SemMetric::getStatus, status);
        }
        return metricMapper.selectList(q);
    }

    public com.wisedata.common.web.PageResult<SemMetric> pageMetrics(String status, String metricType,
                                                                     String keyword,
                                                                     com.wisedata.common.web.PageQuery query) {
        var q = new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(SemMetric::getId);
        if (status != null && !status.isBlank()) {
            q.eq(SemMetric::getStatus, status);
        }
        if (metricType != null && !metricType.isBlank() && !"ALL".equalsIgnoreCase(metricType.trim())) {
            q.eq(SemMetric::getMetricType, metricType.trim().toUpperCase());
        }
        com.wisedata.core.persistence.KeywordFilters.applyOrLike(q, keyword, SemMetric::getCode, SemMetric::getName);
        return com.wisedata.core.persistence.MapperPage.select(metricMapper, q, query);
    }

    public SemMetric saveMetricDraft(SemMetric metric) {
        long projectId = ProjectContextHolder.requireProjectId();
        if (metric.getId() != null) {
            requireMetric(metric.getId());
        }
        metric.setProjectId(projectId);
        metric.setStatus(SemanticStatus.DRAFT.name());
        metric.setVersionNo(metric.getVersionNo() != null ? metric.getVersionNo() : 0);
        if (metric.getOrigin() == null || metric.getOrigin().isBlank()) {
            metric.setOrigin("MANUAL");
        }
        if (metric.getMetricType() == null || metric.getMetricType().isBlank()) {
            metric.setMetricType(MetricType.ATOMIC.name());
        }
        metricModelValidator.normalizeDraft(metric);
        if (metric.getId() == null) {
            metric.setCreatedAt(LocalDateTime.now());
            metricMapper.insert(metric);
        } else {
            metricMapper.updateById(metric);
        }
        metricDependencyService.syncFromMetric(metric);
        return metric;
    }

    public void deleteMetric(Long id) {
        requireMetric(id);
        metricMapper.deleteById(id);
        bindingMapper.delete(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "METRIC")
                .eq(SemBinding::getLogicalId, id));
    }

    public SemEntity saveEntityDraft(SemEntity entity) {
        long projectId = ProjectContextHolder.requireProjectId();
        if (entity.getId() != null) {
            requireEntity(entity.getId());
        }
        entity.setProjectId(projectId);
        entity.setStatus(SemanticStatus.DRAFT.name());
        entity.setVersionNo(entity.getVersionNo() != null ? entity.getVersionNo() : 0);
        entity.setUpdatedAt(LocalDateTime.now());
        if (entity.getId() == null) {
            entity.setCreatedAt(LocalDateTime.now());
            entityMapper.insert(entity);
        } else {
            entityMapper.updateById(entity);
        }
        return entity;
    }

    public List<SemDimension> listDimensions(String status) {
        var q = new LambdaQueryWrapper<SemDimension>()
                .eq(SemDimension::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(SemDimension::getId);
        if (status != null && !status.isBlank()) {
            q.eq(SemDimension::getStatus, status);
        }
        return dimensionMapper.selectList(q);
    }

    public com.wisedata.common.web.PageResult<SemDimension> pageDimensions(String status, String keyword,
                                                                           com.wisedata.common.web.PageQuery query) {
        var q = new LambdaQueryWrapper<SemDimension>()
                .eq(SemDimension::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(SemDimension::getId);
        if (status != null && !status.isBlank()) {
            q.eq(SemDimension::getStatus, status);
        }
        com.wisedata.core.persistence.KeywordFilters.applyOrLike(q, keyword, SemDimension::getCode, SemDimension::getName);
        return com.wisedata.core.persistence.MapperPage.select(dimensionMapper, q, query);
    }

    public SemDimension saveDimensionDraft(SemDimension dimension) {
        long projectId = ProjectContextHolder.requireProjectId();
        if (dimension.getId() != null) {
            requireDimension(dimension.getId());
        }
        dimension.setProjectId(projectId);
        dimension.setStatus(SemanticStatus.DRAFT.name());
        dimension.setVersionNo(dimension.getVersionNo() != null ? dimension.getVersionNo() : 0);
        if (dimension.getOrigin() == null || dimension.getOrigin().isBlank()) {
            dimension.setOrigin("MANUAL");
        }
        if (dimension.getId() == null) {
            dimension.setCreatedAt(LocalDateTime.now());
            dimensionMapper.insert(dimension);
        } else {
            dimensionMapper.updateById(dimension);
        }
        return dimension;
    }

    public void deleteDimension(Long id) {
        requireDimension(id);
        dimensionMapper.deleteById(id);
        bindingMapper.delete(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "DIMENSION")
                .eq(SemBinding::getLogicalId, id));
    }

    public List<SemEntity> listEntities(String status) {
        var q = new LambdaQueryWrapper<SemEntity>()
                .eq(SemEntity::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(SemEntity::getId);
        if (status != null && !status.isBlank()) {
            q.eq(SemEntity::getStatus, status);
        }
        return entityMapper.selectList(q);
    }

    public com.wisedata.common.web.PageResult<SemEntity> pageEntities(String status, com.wisedata.common.web.PageQuery query) {
        var q = new LambdaQueryWrapper<SemEntity>()
                .eq(SemEntity::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(SemEntity::getId);
        if (status != null && !status.isBlank()) {
            q.eq(SemEntity::getStatus, status);
        }
        return com.wisedata.core.persistence.MapperPage.select(entityMapper, q, query);
    }

    public com.wisedata.common.web.PageResult<SemBinding> pageBindings(Long datasetId, com.wisedata.common.web.PageQuery query) {
        if (datasetId != null) {
            datasetService.getById(datasetId);
            return com.wisedata.core.persistence.MapperPage.select(bindingMapper, new LambdaQueryWrapper<SemBinding>()
                    .eq(SemBinding::getDatasetId, datasetId)
                    .orderByDesc(SemBinding::getId), query);
        }
        return com.wisedata.common.web.MemoryPages.slice(listBindings(null), query);
    }

    public void deleteEntity(Long id) {
        requireEntity(id);
        entityMapper.deleteById(id);
    }

    public List<SemBinding> listBindings(Long datasetId) {
        if (datasetId != null) {
            datasetService.getById(datasetId);
            return bindingMapper.selectList(new LambdaQueryWrapper<SemBinding>()
                    .eq(SemBinding::getDatasetId, datasetId)
                    .orderByDesc(SemBinding::getId));
        }
        List<Long> dsIds = datasetService.list().stream().map(DsDataset::getId).filter(Objects::nonNull).toList();
        List<Long> metricIds = listMetrics(null).stream().map(SemMetric::getId).toList();
        List<Long> dimIds = listDimensions(null).stream().map(SemDimension::getId).toList();
        if (dsIds.isEmpty() && metricIds.isEmpty() && dimIds.isEmpty()) {
            return List.of();
        }
        var q = new LambdaQueryWrapper<SemBinding>().orderByDesc(SemBinding::getId);
        q.and(w -> {
            boolean needsOr = false;
            if (!dsIds.isEmpty()) {
                w.in(SemBinding::getDatasetId, dsIds);
                needsOr = true;
            }
            if (!metricIds.isEmpty()) {
                if (needsOr) {
                    w.or();
                }
                w.nested(n -> n.eq(SemBinding::getLogicalType, "METRIC").in(SemBinding::getLogicalId, metricIds));
                needsOr = true;
            }
            if (!dimIds.isEmpty()) {
                if (needsOr) {
                    w.or();
                }
                w.nested(n -> n.eq(SemBinding::getLogicalType, "DIMENSION").in(SemBinding::getLogicalId, dimIds));
            }
        });
        return bindingMapper.selectList(q);
    }

    public SemBinding saveBinding(SemBinding binding) {
        if (binding.getDatasetId() != null) {
            datasetService.getById(binding.getDatasetId());
        }
        if ("METRIC".equalsIgnoreCase(binding.getLogicalType()) && binding.getLogicalId() != null) {
            requireMetric(binding.getLogicalId());
        }
        if ("DIMENSION".equalsIgnoreCase(binding.getLogicalType()) && binding.getLogicalId() != null) {
            requireDimension(binding.getLogicalId());
        }
        if ("METRIC".equalsIgnoreCase(binding.getLogicalType()) && binding.getDatasetId() != null) {
            boolean allowOdsForAskDraft = AskSemanticCatalogMaintainer.ORIGIN_ASK.equalsIgnoreCase(binding.getOrigin());
            sourceEligibilityService.assertEligible(binding.getDatasetId(), allowOdsForAskDraft);
        }
        if (binding.getStatus() == null) {
            binding.setStatus(SemanticStatus.DRAFT.name());
        }
        if (binding.getOrigin() == null) {
            binding.setOrigin("MANUAL");
        }
        if (binding.getId() == null) {
            bindingMapper.insert(binding);
        } else {
            bindingMapper.updateById(binding);
        }
        return binding;
    }

    public void deleteBinding(Long id) {
        bindingMapper.deleteById(id);
    }

    public SemDimension publishDimension(Long id) {
        SemDimension d = requireDimension(id);
        d.setStatus(SemanticStatus.PUBLISHED.name());
        dimensionMapper.updateById(d);
        bindingMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "DIMENSION")
                .eq(SemBinding::getLogicalId, id)
                .set(SemBinding::getStatus, SemanticStatus.PUBLISHED.name()));
        return d;
    }

    public GovApproval submitForApproval(String targetType, Long targetId, String submittedBy) {
        GovApproval approval = new GovApproval();
        approval.setTargetType(targetType);
        approval.setTargetId(targetId);
        approval.setStatus(SemanticStatus.PENDING_APPROVAL.name());
        approval.setSubmittedBy(submittedBy);
        approval.setProjectId(ProjectContextHolder.requireProjectId());
        approval.setCreatedAt(LocalDateTime.now());
        approvalMapper.insert(approval);
        applicationEventPublisher.publishEvent(new GovApprovalCreatedEvent(
                this, approval.getId(), targetType, targetId, approval.getProjectId()));
        if ("sem_metric".equals(targetType) && targetId != null) {
            SemMetric metric = requireMetric(targetId);
            if (!SemanticStatus.PUBLISHED.name().equals(metric.getStatus())) {
                metric.setStatus(SemanticStatus.PENDING_APPROVAL.name());
                metricMapper.updateById(metric);
            }
        }
        return approval;
    }

    public List<SemMetric> listPublishedMetrics() {
        return metricMapper.selectList(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemMetric::getStatus, SemanticStatus.PUBLISHED.name()));
    }

    public SemMetric publishMetric(Long id) {
        SemMetric metric = requireMetric(id);
        if (governanceProperties.isMetricPublishApproval()) {
            throw new BizException("已开启指标发布审批，请通过「提交审批」流程发布");
        }
        inheritDomainFromSourceDataset(metric);
        metricModelValidator.validateForPublish(metric);
        metric.setStatus(SemanticStatus.PUBLISHED.name());
        metricMapper.updateById(metric);
        metricLineageRecorder.onMetricPublished(metric);
        bindingMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "METRIC")
                .eq(SemBinding::getLogicalId, id)
                .set(SemBinding::getStatus, SemanticStatus.PUBLISHED.name()));
        return metric;
    }

    private SemMetric requireMetric(Long id) {
        SemMetric m = metricMapper.selectById(id);
        if (m == null) {
            throw new BizException("metric not found");
        }
        ProjectResourceGuard.assertSameProject(m.getProjectId(), "指标");
        return m;
    }

    private SemDimension requireDimension(Long id) {
        SemDimension d = dimensionMapper.selectById(id);
        if (d == null) {
            throw new BizException("dimension not found");
        }
        ProjectResourceGuard.assertSameProject(d.getProjectId(), "维度");
        return d;
    }

    public void inheritDomainFromSourceDataset(SemMetric metric) {
        if (metric == null || metric.getDomainId() != null) {
            return;
        }
        Long datasetId = resolveMetricDatasetId(metric);
        if (datasetId == null) {
            return;
        }
        DsDataset ds = datasetService.getById(datasetId);
        if (ds != null && ds.getDomainId() != null) {
            metric.setDomainId(ds.getDomainId());
            metricMapper.updateById(metric);
        }
    }

    private Long resolveMetricDatasetId(SemMetric metric) {
        if (metric.getSourceDatasetId() != null) {
            return metric.getSourceDatasetId();
        }
        SemBinding binding = bindingMapper.selectOne(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "METRIC")
                .eq(SemBinding::getLogicalId, metric.getId())
                .last("LIMIT 1"));
        return binding != null ? binding.getDatasetId() : null;
    }

    private SemEntity requireEntity(Long id) {
        SemEntity e = entityMapper.selectById(id);
        if (e == null) {
            throw new BizException("entity not found");
        }
        ProjectResourceGuard.assertSameProject(e.getProjectId(), "实体");
        return e;
    }
}