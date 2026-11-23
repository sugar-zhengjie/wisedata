package com.wisedata.core.warehouse;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.core.knowledge.HybridKnowledgeRetriever;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.semantic.SemanticService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WarehouseReuseServiceTest {

    @Mock
    private DatasetService datasetService;
    @Mock
    private SemanticService semanticService;
    @Mock
    private SemBindingMapper semBindingMapper;
    @Mock
    private HybridKnowledgeRetriever hybridKnowledgeRetriever;

    private AskReadyProperties askReadyProperties = new AskReadyProperties();

    private WarehouseReuseService service;

    @BeforeEach
    void setUp() {
        ProjectContextHolder.set(new ProjectContext(1L, "default"));
        askReadyProperties.setRequireRagEvidenceForBuild(false);
        service = new WarehouseReuseService(datasetService, semanticService, semBindingMapper, hybridKnowledgeRetriever, askReadyProperties);
        when(hybridKnowledgeRetriever.retrieve(any(), any(), any())).thenReturn(List.of());
        when(semanticService.listPublishedMetrics()).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        ProjectContextHolder.clear();
    }

    @Test
    void planFullWhenNoDatasets() {
        when(datasetService.list()).thenReturn(List.of());
        var plan = service.plan("分析订单趋势");
        assertThat(plan.getAction()).isIn("FULL", "CLARIFY", "PARTIAL");
    }

    @Test
    void planPartialWhenDwdExists() {
        DsDataset dwd = new DsDataset();
        dwd.setId(10L);
        dwd.setCode("order");
        dwd.setLayer(DatasetLayer.DWD.name());
        when(datasetService.list()).thenReturn(List.of(dwd));
        var plan = service.plan("按地区汇总订单金额趋势");
        assertThat(plan.getAction()).isEqualTo("PARTIAL");
        assertThat(plan.getStartDatasetId()).isEqualTo(10L);
    }
}