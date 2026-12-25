package com.wisedata.core.analytics;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.analytics.dto.AdHocMeasure;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.CompileOutcome;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.semantic.SemanticService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AskDslValidatorTest {

    @Mock
    DatasetService datasetService;
    @Mock
    SemanticService semanticService;
    @Mock
    SemanticQueryCompiler semanticQueryCompiler;

    @InjectMocks
    AskDslValidator validator;

    @BeforeEach
    void project() {
        ProjectContextHolder.set(new ProjectContext(1L, "p1"));
    }

    @AfterEach
    void clear() {
        ProjectContextHolder.clear();
    }

    @Test
    void rejectsUnknownDimensionColumn() {
        AnalyticsQuery query = new AnalyticsQuery();
        query.setDatasetId(5L);
        query.setExploreQuery(true);
        query.setDimensions(List.of("unknown_col"));
        query.setAdHocMeasures(List.of(new AdHocMeasure()));
        query.getAdHocMeasures().get(0).setAlias("m");
        query.getAdHocMeasures().get(0).setLabel("m");
        DsDataset ds = new DsDataset();
        ds.setId(5L);
        ds.setProjectId(1L);
        when(datasetService.getById(5L)).thenReturn(ds);
        when(datasetService.listColumnsForAnalytics(5L)).thenReturn(List.of(column("patient_id")));
        AskDslValidator.ValidationResult result = validator.validate(query);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrorMessage()).contains("unknown_col");
    }

    @Test
    void acceptsValidExploreWhenCompileOk() {
        AnalyticsQuery query = new AnalyticsQuery();
        query.setDatasetId(5L);
        query.setExploreQuery(true);
        query.setDimensions(List.of("patient_id"));
        AdHocMeasure m = new AdHocMeasure();
        m.setAlias("cnt");
        m.setLabel("cnt");
        m.setSqlExpr("COUNT(*)");
        query.setAdHocMeasures(List.of(m));
        DsDataset ds = new DsDataset();
        ds.setId(5L);
        ds.setProjectId(1L);
        when(datasetService.getById(5L)).thenReturn(ds);
        when(datasetService.listColumnsForAnalytics(5L)).thenReturn(List.of(column("patient_id")));
        when(semanticQueryCompiler.compile(any(), anyBoolean()))
                .thenReturn(CompileOutcome.success(query, "SELECT 1", null));
        AskDslValidator.ValidationResult result = validator.validate(query);
        assertThat(result.isValid()).isTrue();
    }

    private static DsDatasetColumn column(String name) {
        DsDatasetColumn c = new DsDatasetColumn();
        c.setColumnName(name);
        return c;
    }
}