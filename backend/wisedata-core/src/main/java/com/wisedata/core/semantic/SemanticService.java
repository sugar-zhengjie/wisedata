package com.wisedata.core.semantic;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.MetricType;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.dataset.DatasetService;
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
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SemanticService {

    private final SemEntityMapper entityMapper;
    private final SemMetricMapper metricMapper;
    private final SemDimensionMapper dimensionMapper;
    private final GovApprovalMapper approvalMapper;
    private final SemBindingMapper bindingMapper;
    private final MetricModelValidator metricModelValidator;
    private final MetricLineageRecorder metricLineageRecorder;

    public List<SemMetric> listMetrics(String status) {
        var q = new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(SemMetric::getId);
        if (status != null && !status.isBlank()) {
            q.eq(SemMetric::getStatus, status);
        }
        return metricMapper.selectList(q);
    }

    public SemMetric saveMetricDraft(SemMetric metric) {
        metric.setProjectId(ProjectContextHolder.requireProjectId());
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
        return metric;
    }

    public void deleteMetric(Long id) {
        metricMapper.deleteById(id);
        bindingMapper.delete(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "METRIC")
                .eq(SemBinding::getLogicalId, id));
    }

    public SemEntity saveEntityDraft(SemEntity entity) {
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
        var q = new LambdaQueryWrapper<SemDimension>().orderByDesc(SemDimension::getId);
        if (status != null && !status.isBlank()) {
            q.eq(SemDimension::getStatus, status);
        }
        return dimensionMapper.selectList(q);
    }

    public SemDimension saveDimensionDraft(SemDimension dimension) {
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
        dimensionMapper.deleteById(id);
        bindingMapper.delete(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "DIMENSION")
                .eq(SemBinding::getLogicalId, id));
    }

    public List<SemEntity> listEntities(String status) {
        var q = new LambdaQueryWrapper<SemEntity>().orderByDesc(SemEntity::getId);
        if (status != null && !status.isBlank()) {
            q.eq(SemEntity::getStatus, status);
        }
        return entityMapper.selectList(q);
    }

    public void deleteEntity(Long id) {
        entityMapper.deleteById(id);
    }

    public List<SemBinding> listBindings(Long datasetId) {
        var q = new LambdaQueryWrapper<SemBinding>().orderByDesc(SemBinding::getId);
        if (datasetId != null) {
            q.eq(SemBinding::getDatasetId, datasetId);
        }
        return bindingMapper.selectList(q);
    }

    public SemBinding saveBinding(SemBinding binding) {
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
        SemDimension d = dimensionMapper.selectById(id);
        if (d == null) {
            throw new BizException("dimension not found");
        }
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
        approval.setProjectId(com.wisedata.common.context.ProjectContextHolder.requireProjectId());
        approval.setCreatedAt(LocalDateTime.now());
        approvalMapper.insert(approval);
        return approval;
    }

    public List<SemMetric> listPublishedMetrics() {
        return metricMapper.selectList(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, com.wisedata.common.context.ProjectContextHolder.requireProjectId())
                .eq(SemMetric::getStatus, SemanticStatus.PUBLISHED.name()));
    }

    public SemMetric publishMetric(Long id) {
        SemMetric metric = metricMapper.selectById(id);
        if (metric == null) {
            throw new BizException("metric not found");
        }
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
}