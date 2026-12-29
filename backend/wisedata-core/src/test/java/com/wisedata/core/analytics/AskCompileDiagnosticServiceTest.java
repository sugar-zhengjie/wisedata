package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.analytics.dto.AskPlanAttempt;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsDatasetColumn;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AskCompileDiagnosticServiceTest {

    @Mock
    DatasetService datasetService;

    @Test
    void classifiesMissingColumnFromValidation() {
        DsDataset ds = new DsDataset();
        ds.setId(1L);
        ds.setCode("demo");
        DsDatasetColumn col = new DsDatasetColumn();
        col.setColumnName("patient_id");
        when(datasetService.listWarehouseSemantic()).thenReturn(List.of(ds));
        when(datasetService.listColumnsForAnalytics(1L)).thenReturn(List.of(col));

        AskEvidencePack pack = AskEvidencePack.builder()
                .catalogText("表 demo id=1 layer=ODS sql_from_table=t\n- patient_id\n")
                .tables(List.of(AskEvidencePack.TableRef.builder().datasetId(1L).datasetCode("demo").build()))
                .build();

        AnalyticsProperties props = new AnalyticsProperties();
        AskCompileDiagnosticService svc = new AskCompileDiagnosticService(datasetService, props);
        var d = svc.diagnose(pack, AskPlanAttempt.Status.OK, null,
                "维度列不在白名单: etiology", false, false);
        assertThat(d.primaryCategory()).isEqualTo(AskCompileDiagnosticService.Category.COLUMN_NOT_FOUND);
        assertThat(svc.formatUserMessage(d)).contains("etiology");
    }

    @Test
    void planLlmFailedWithAmbiguousTablesUsesSecondary() {
        DsDataset ds = new DsDataset();
        ds.setId(1L);
        ds.setCode("a");
        when(datasetService.listWarehouseSemantic()).thenReturn(List.of(ds));
        DsDatasetColumn col = new DsDatasetColumn();
        col.setColumnName("x");
        when(datasetService.listColumnsForAnalytics(1L)).thenReturn(List.of(col));
        List<AskEvidencePack.TableRef> tables = List.of(
                ref(24L, "wide", 0.031, 1),
                ref(25L, "ae", 0.030, 2));
        AskEvidencePack pack = AskEvidencePack.builder()
                .catalogText("表 a id=1\n")
                .tables(tables)
                .build();
        AnalyticsProperties props = new AnalyticsProperties();
        AskCompileDiagnosticService svc = new AskCompileDiagnosticService(datasetService, props);
        var d = svc.diagnose(pack, AskPlanAttempt.Status.LLM_ERROR, "gateway", null, false, false);
        assertThat(d.primaryCategory()).isEqualTo(AskCompileDiagnosticService.Category.PLAN_LLM_FAILED);
        assertThat(d.secondaryCategory()).isEqualTo(AskCompileDiagnosticService.Category.AMBIGUOUS_TABLE);
    }

    private static AskEvidencePack.TableRef ref(Long id, String code, double score, int rank) {
        return AskEvidencePack.TableRef.builder()
                .datasetId(id)
                .datasetCode(code)
                .recallScore(score)
                .recallRank(rank)
                .build();
    }
}