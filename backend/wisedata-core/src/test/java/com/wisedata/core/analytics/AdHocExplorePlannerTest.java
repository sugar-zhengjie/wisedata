package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.ExplorePlan;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.semantic.SemanticService;
import com.wisedata.core.warehouse.WarehouseDatasetService;
import com.wisedata.core.datasource.JdbcDataSourceConnector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdHocExplorePlannerTest {

    private static final String Q1 =
            "按**治疗臂**和**国家**，统计随机入组受试者人数、平均年龄与平均 BMI；仅包含已随机（`rand_date` 非空）的受试者。";

    private static final String Q2 =
            "在**治疗组**中，生物标志物基线**阳性**（`demographics.biomarker_status = Positive`）受试者占比，"
                    + "并按 **ECOG 0–1 vs ≥2** 分层展示。";

    @Mock
    DatasetService datasetService;
    @Mock
    WarehouseDatasetService warehouseDatasetService;
    @Mock
    SemanticService semanticService;
    @Mock
    SemBindingMapper bindingMapper;
    @Mock
    JdbcDataSourceConnector jdbc;

    AnalyticsProperties analyticsProperties = new AnalyticsProperties();
    AdHocExplorePlanner planner;

    @BeforeEach
    void setUp() {
        analyticsProperties.setExploreWithoutPublishedMetric(true);
        planner = new AdHocExplorePlanner(
                analyticsProperties, datasetService, warehouseDatasetService, semanticService, bindingMapper);
        when(semanticService.listPublishedMetrics()).thenReturn(List.of());
        when(semanticService.listDimensions(isNull())).thenReturn(List.of());
        when(warehouseDatasetService.warehouse()).thenReturn(jdbc);
        when(jdbc.getDialect()).thenReturn("PGSQL");
    }

    @Test
    void plansPharmaQuestion2AgainstDemographicsOds() {
        DsDataset ds = new DsDataset();
        ds.setId(42L);
        ds.setCode("demographics_raw");
        ds.setName("demographics");
        ds.setLayer("ODS");
        when(datasetService.listWarehouseSemantic()).thenReturn(List.of(ds));
        when(datasetService.listColumnsForAnalytics(42L)).thenReturn(demographicsColumnsQ2());

        Optional<ExplorePlan> plan = planner.tryPlan(Q2, null);

        assertThat(plan).isPresent();
        assertThat(plan.get().query().getDimensions()).containsExactly("ecog");
        assertThat(plan.get().query().getFilters()).isEmpty();
        assertThat(plan.get().query().getAdHocMeasures()).hasSize(1);
        assertThat(plan.get().query().getDimensionGroupExprs()).isEmpty();
    }

    private static final String Q5_AE_ONLY =
            "按 **MedDRA SOC**（`ae_soc`）汇总 AE 报告条数 Top 10。";

    @Test
    void plansPharmaQuestion5AeSocRowCounts() {
        DsDataset ae = new DsDataset();
        ae.setId(50L);
        ae.setCode("adverse_events_raw");
        ae.setName("adverse_events");
        ae.setLayer("ODS");
        when(datasetService.listWarehouseSemantic()).thenReturn(List.of(ae));
        when(datasetService.listColumnsForAnalytics(50L)).thenReturn(columnList(
                new String[] {"patient_id", "ae_soc", "ae_term", "ae_grade"}));

        Optional<ExplorePlan> plan = planner.tryPlan(Q5_AE_ONLY, null);

        assertThat(plan).isPresent();
        assertThat(plan.get().query().getDimensions()).containsExactly("ae_soc");
        assertThat(plan.get().query().getAdHocMeasures()).anyMatch(m -> m.getAlias().startsWith("count_rows"));
        assertThat(plan.get().query().getLimit()).isEqualTo(10);
    }

    private static final String Q17_IMBRAVE =
            "按 **Child-Pugh A vs B** 分层，比较两臂的 **客观缓解率**（`objective_response = 1`）。";

    @Test
    void plansPharmaQuestion17ImbraveOrrByChildPughAndArm() {
        DsDataset ds = new DsDataset();
        ds.setId(77L);
        ds.setCode("test_ods_imbrave150_simulated");
        ds.setName("imbrave150");
        ds.setLayer("ODS");
        when(datasetService.listWarehouseSemantic()).thenReturn(List.of(ds));
        when(datasetService.listColumnsForAnalytics(77L)).thenReturn(columnList(new String[] {
                "patient_id", "arm", "child_pugh_class", "objective_response"
        }));

        Optional<ExplorePlan> plan = planner.tryPlan(Q17_IMBRAVE, null);

        assertThat(plan).isPresent();
        assertThat(plan.get().query().getDimensions()).containsExactly("child_pugh_class", "arm");
        assertThat(plan.get().query().getFilters()).noneMatch(f -> "objective_response".equals(f.getColumn()));
        assertThat(plan.get().query().getAdHocMeasures()).anyMatch(m ->
                m.getAlias().startsWith("ratio_") && m.getSqlExpr().contains("objective_response"));
    }

    @Test
    void plansPharmaQuestion1AgainstDemographicsOds() {
        DsDataset ds = new DsDataset();
        ds.setId(42L);
        ds.setCode("demographics_raw");
        ds.setName("demographics");
        ds.setLayer("ODS");
        when(datasetService.listWarehouseSemantic()).thenReturn(List.of(ds));
        when(datasetService.listColumnsForAnalytics(42L)).thenReturn(demographicsColumns());

        Optional<ExplorePlan> plan = planner.tryPlan(Q1, null);

        assertThat(plan).isPresent();
        assertThat(plan.get().query().getDatasetId()).isEqualTo(42L);
        assertThat(plan.get().query().getDimensions()).containsExactly("treatment_arm", "country");
        assertThat(plan.get().query().getAdHocMeasures()).hasSize(3);
        assertThat(plan.get().query().isExploreQuery()).isTrue();
    }

    private static List<DsDatasetColumn> demographicsColumnsQ2() {
        String[] names = {
                "patient_id", "treatment_arm", "biomarker_status", "ecog"
        };
        return columnList(names);
    }

    private static List<DsDatasetColumn> demographicsColumns() {
        String[] names = {
                "patient_id", "country", "rand_date", "treatment_arm", "age", "bmi"
        };
        return columnList(names);
    }

    private static List<DsDatasetColumn> columnList(String[] names) {
        return java.util.Arrays.stream(names).map(n -> {
            DsDatasetColumn c = new DsDatasetColumn();
            c.setColumnName(n);
            return c;
        }).toList();
    }
}