package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.knowledge.HybridKnowledgeRetriever;
import com.wisedata.core.knowledge.SchemaVectorService;
import com.wisedata.core.model.AiModelRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AskEvidencePackBuilderTest {

    @Mock
    AnalyticsProperties analyticsProperties;
    @Mock
    AskSchemaRecallService schemaRecallService;
    @Mock
    TermResolutionService termResolutionService;
    @Mock
    AnalyticsRetrievalService retrievalService;
    @Mock
    HybridKnowledgeRetriever hybridKnowledgeRetriever;
    @Mock
    WarehouseCatalogFormatter catalogFormatter;
    @Mock
    AiModelRegistry aiModelRegistry;
    @Mock
    DatasetService datasetService;

    AskEvidencePackBuilder builder;

    @BeforeEach
    void setUp() {
        builder = new AskEvidencePackBuilder(
                analyticsProperties,
                schemaRecallService,
                termResolutionService,
                retrievalService,
                hybridKnowledgeRetriever,
                catalogFormatter,
                aiModelRegistry,
                null);
        when(analyticsProperties.isAskEvidenceRewrite()).thenReturn(false);
        when(analyticsProperties.getRetrievalTopK()).thenReturn(8);
        when(termResolutionService.resolve(anyString())).thenReturn(List.of());
        when(retrievalService.metricCandidates(anyString(), anyInt())).thenReturn(List.of());
        when(hybridKnowledgeRetriever.retrieve(anyString(), anyString(), any())).thenReturn(List.of());
    }

    @Test
    void buildMergesSchemaRecallAndCatalog() {
        var table = AskEvidencePack.TableRef.builder()
                .datasetId(10L)
                .datasetCode("adverse_events_raw")
                .storageRef("adverse_events_raw")
                .layer("ODS")
                .build();
        when(schemaRecallService.recall(anyString())).thenReturn(
                new AskSchemaRecallService.SchemaRecallResult(List.of(table), List.of("patient_id")));
        when(catalogFormatter.formatRecalledTables(anyString(), any())).thenReturn("表 adverse_events_raw id=10");
        AskEvidencePack pack = builder.build("按治疗臂汇总 AE");
        assertThat(pack.getTables()).hasSize(1);
        assertThat(pack.getColumnNames()).contains("patient_id");
        assertThat(pack.getCatalogText()).contains("adverse_events_raw");
    }
}