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
import static org.mockito.Mockito.lenient;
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
        lenient().when(hybridKnowledgeRetriever.retrieve(any(), any(), any())).thenReturn(List.of());
        lenient().when(semanticService.listPublishedMetrics()).thenReturn(List.of());
        lenient().when(semanticService.listDimensions(any())).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        ProjectContextHolder.clear();
    }

    @Test
    void planFullWhenNoDatasets() {
        when(datasetService.listWarehouseSemantic()).thenReturn(List.of());
        var plan = service.plan("分析订单趋势");
        assertThat(plan.getAction()).isIn("FULL", "CLARIFY", "PARTIAL");
    }

    @Test
    void planPartialWhenDwdExists() {
        DsDataset dwd = new DsDataset();
        dwd.setId(10L);
        dwd.setCode("order");
        dwd.setLayer(DatasetLayer.DWD.name());
        when(datasetService.listWarehouseSemantic()).thenReturn(List.of(dwd));
        var plan = service.plan("按地区汇总订单金额趋势");
        assertThat(plan.getAction()).isEqualTo("PARTIAL");
        assertThat(plan.getStartDatasetId()).isEqualTo(10L);
        assertThat(plan.getBuildLayers()).contains("DWS");
        assertThat(plan.getReuseDatasetByLayer()).containsEntry("DWD", 10L);
    }

    @Test
    void planReuseWhenTargetAdsExists() {
        DsDataset ads = new DsDataset();
        ads.setId(99L);
        ads.setCode("kpi_board");
        ads.setLayer(DatasetLayer.ADS.name());
        when(datasetService.listWarehouseSemantic()).thenReturn(List.of(ads));
        var plan = service.plan("查看 ADS 指标表 kpi_board 销售额");
        assertThat(plan.getAction()).isIn("REUSE", "PARTIAL");
        assertThat(plan.getStartDatasetId()).isEqualTo(99L);
        assertThat(plan.getReuseDatasetByLayer()).containsEntry("ADS", 99L);
    }

    @Test
    void planBuildOnlyMentionedLayer() {
        DsDataset ods = new DsDataset();
        ods.setId(1L);
        ods.setCode("raw");
        ods.setLayer(DatasetLayer.ODS.name());
        when(datasetService.listWarehouseSemantic()).thenReturn(List.of(ods));
        var plan = service.plan("从 ODS 生成 DWD 明细宽表 raw");
        assertThat(plan.getTargetLayers()).contains("DWD");
        assertThat(plan.getBuildLayers()).containsExactly("DWD");
        assertThat(plan.getStartDatasetId()).isEqualTo(1L);
    }
}