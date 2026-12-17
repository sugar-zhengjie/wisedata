package com.wisedata.core.semantic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.CatLineageEdge;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.CatLineageEdgeMapper;
import com.wisedata.core.mapper.SemBindingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class MetricLineageRecorder {

    private final CatLineageEdgeMapper lineageMapper;
    private final SemBindingMapper bindingMapper;
    private final DatasetService datasetService;

    public void onMetricPublished(SemMetric metric) {
        if (metric == null || metric.getId() == null) {
            return;
        }
        long projectId = ProjectContextHolder.requireProjectId();
        String metricRef = "metric:" + metric.getId();
        SemBinding binding = bindingMapper.selectOne(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "METRIC")
                .eq(SemBinding::getLogicalId, metric.getId())
                .last("LIMIT 1"));
        Long datasetId = metric.getSourceDatasetId();
        if (binding != null && binding.getDatasetId() != null) {
            datasetId = binding.getDatasetId();
        }
        if (datasetId == null) {
            return;
        }
        link(projectId, metricRef, "dataset:" + datasetId);
        DsDataset dataset = datasetService.getById(datasetId);
        if (dataset != null && dataset.getStorageRef() != null) {
            link(projectId, "dataset:" + datasetId, "table:" + dataset.getStorageRef());
        }
        if (metric.getBaseMetricId() != null) {
            link(projectId, metricRef, "metric:" + metric.getBaseMetricId());
        }
    }

    private void link(long projectId, String fromRef, String toRef) {
        Long count = lineageMapper.selectCount(new LambdaQueryWrapper<CatLineageEdge>()
                .eq(CatLineageEdge::getProjectId, projectId)
                .eq(CatLineageEdge::getFromRef, fromRef)
                .eq(CatLineageEdge::getToRef, toRef));
        if (count != null && count > 0) {
            return;
        }
        CatLineageEdge edge = new CatLineageEdge();
        edge.setProjectId(projectId);
        edge.setFromRef(fromRef);
        edge.setToRef(toRef);
        edge.setEdgeType("SEMANTIC");
        edge.setCreatedAt(LocalDateTime.now());
        lineageMapper.insert(edge);
    }
}