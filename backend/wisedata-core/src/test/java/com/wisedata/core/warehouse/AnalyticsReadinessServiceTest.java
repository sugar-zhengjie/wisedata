package com.wisedata.core.warehouse;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.knowledge.HybridKnowledgeRetriever;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.semantic.SemanticService;
import com.wisedata.core.warehouse.dto.AnalyticsReadinessDecision;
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
class AnalyticsReadinessServiceTest {

    @Mock
    private DatasetService datasetService;
    @Mock
    private SemanticService semanticService;
    @Mock
    private SemBindingMapper semBindingMapper;
    @Mock
    private HybridKnowledgeRetriever hybridKnowledgeRetriever;

    private AnalyticsReadinessService service;

    @BeforeEach
    void setUp() {
        ProjectContextHolder.set(new ProjectContext(1L, "default"));
        AskReadyProperties props = new AskReadyProperties();
        props.setRequireRagEvidenceForBuild(false);
        WarehouseReuseService reuse = new WarehouseReuseService(
                datasetService, semanticService, semBindingMapper, hybridKnowledgeRetriever, props);
        service = new AnalyticsReadinessService(reuse);
        lenient().when(hybridKnowledgeRetriever.retrieve(any(), any(), any())).thenReturn(List.of());
        lenient().when(semanticService.listPublishedMetrics()).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        ProjectContextHolder.clear();
    }

    @Test
    void proceedWhenOnlyDwdButClassifiedPartial() {
        DsDataset dwd = new DsDataset();
        dwd.setId(10L);
        dwd.setLayer(DatasetLayer.DWD.name());
        when(datasetService.listWarehouseSemantic()).thenReturn(List.of(dwd));
        var decision = service.evaluate("按地区汇总订单金额", null);
        assertThat(decision.getPlan().getAction()).isEqualTo("PARTIAL");
        assertThat(decision.getOutcome()).isEqualTo(AnalyticsReadinessDecision.Outcome.PROCEED);
        assertThat(decision.getPreferredDatasetId()).isEqualTo(10L);
    }

    @Test
    void clarifyOnEmptyMessage() {
        var decision = service.evaluate("  ", null);
        assertThat(decision.getOutcome()).isEqualTo(AnalyticsReadinessDecision.Outcome.CLARIFY);
    }
}