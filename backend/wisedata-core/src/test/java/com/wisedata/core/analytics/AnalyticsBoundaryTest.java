package com.wisedata.core.analytics;

import com.wisedata.common.enums.AnalyticsDegradeCode;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.CompileOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnalyticsBoundaryTest {

    @Mock
    private SemanticQueryCompiler semanticQueryCompiler;
    @Mock
    private ReadOnlySqlExecutor readOnlySqlExecutor;
    @Mock
    private com.wisedata.core.semantic.SemanticService semanticService;
    @Mock
    private VerifiedQueryService verifiedQueryService;
    @Mock
    private com.wisedata.core.dataset.DatasetService datasetService;
    @Mock
    private AnalyticsQualityGate qualityGate;
    @Mock
    private com.wisedata.core.config.HarnessProperties harnessProperties;

    @Mock
    private TermResolutionService termResolutionService;
    @Mock
    private AnalyticsRetrievalService retrievalService;
    @Mock
    private AnalyticsAskPreflightService preflightService;
    @Mock
    private AnalyticsProvenanceAssembler provenanceAssembler;
    @Mock
    private com.wisedata.core.config.AnalyticsProperties analyticsProperties;
    @Mock
    private FlywheelEventRecorder flywheelEventRecorder;

    @Mock
    private MetricAskClarifyService metricAskClarifyService;
    @Mock
    private LegacyExplorePlannerChain legacyExplorePlannerChain;
    @Mock
    private AskCompilePipeline askCompilePipeline;
    @Mock
    private AskSemanticCatalogMaintainer askSemanticCatalogMaintainer;
    @Mock
    private AskCatalogMaintainerV2 askCatalogMaintainerV2;

    @InjectMocks
    private AnalyticsExecutionService analyticsExecutionService;

    @BeforeEach
    void wireTrustStubs() {
        lenient().when(termResolutionService.resolve(any())).thenReturn(List.of());
        lenient().when(semanticService.listPublishedMetrics()).thenReturn(List.of());
        lenient().when(verifiedQueryService.hints()).thenReturn(List.of());
        lenient().when(retrievalService.metricCandidates(any(), any(Integer.class))).thenReturn(List.of());
        lenient().when(retrievalService.schemaCandidates(any(), any(), any(Integer.class))).thenReturn(List.of());
        lenient().when(analyticsProperties.getRetrievalTopK()).thenReturn(8);
        lenient().when(analyticsProperties.isAskPipelineV2()).thenReturn(false);
        lenient().when(analyticsProperties.isLegacyExplorePlanners()).thenReturn(true);
        lenient().when(preflightService.check(any()))
                .thenReturn(AnalyticsAskPreflightService.PreflightResult.ok());
        lenient().when(metricAskClarifyService.formatUserMessage(any(), any()))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void crossProjectQuestionClarifiesWithoutCompile() {
        AnalyticsExecution planned = analyticsExecutionService.plan("对比一下另一个项目的销售额", null);
        assertThat(planned.isClarify()).isTrue();
        assertThat(planned.getDegradeCode()).isEqualTo(AnalyticsDegradeCode.CROSS_PROJECT);
        assertThat(planned.getUserMessage()).contains("切换项目");
    }

    @Test
    void sameProjectComparePhraseNotBlocked() {
        assertThat(AnalyticsBoundaryGuard.looksCrossProject("本项目和华东地区销售额对比")).isFalse();
    }

    @Test
    void mandatoryFilterAppearsInCompiledSql() {
        AnalyticsQuery query = new AnalyticsQuery();
        query.setMetricCode("sales_amount");
        query.setTimeColumn("order_date");
        query.setTimeStart("2026-01-01");
        query.setTimeEnd("2026-01-31");
        AnalyticsFilter mandatory = new AnalyticsFilter();
        mandatory.setColumn("is_test");
        mandatory.setOp("eq");
        mandatory.setValue("0");
        AnalyticsFilter user = new AnalyticsFilter();
        user.setColumn("region");
        user.setOp("eq");
        user.setValue("华东");
        query.setFilters(List.of(user, mandatory));
        String sql = AnalyticsSqlCompiler.select("MYSQL", "`t`", "SUM(`amount`)", "sales_amount", query);
        assertThat(sql).contains("`is_test` = 0");
        assertThat(sql).contains("`region` = '华东'");
    }

    @Test
    void compileCrossProjectSetsDegradeCode() {
        CompileOutcome outcome = CompileOutcome.failCrossProject(AnalyticsBoundaryGuard.COMPILE_CROSS_PROJECT);
        assertThat(outcome.getDegradeCode()).isEqualTo(AnalyticsDegradeCode.CROSS_PROJECT);
    }

    @Test
    void policyEmptyWhenRowPoliciesAppliedAndNoRows() {
        AnalyticsQuery query = new AnalyticsQuery();
        query.setMetricCode("sales_amount");
        query.setLimit(200);
        when(harnessProperties.getAnalyticsRowLimit()).thenReturn(500);
        CompileOutcome outcome = CompileOutcome.success(query, "SELECT 1", null);
        outcome.setRowPoliciesApplied(true);
        when(semanticQueryCompiler.compile(eq(query), anyBoolean())).thenReturn(outcome);
        when(readOnlySqlExecutor.execute(outcome.getSql(), 200))
                .thenReturn(com.wisedata.core.datasource.model.QueryResult.builder().rows(new ArrayList<>()).build());
        when(qualityGate.assess(query, 0)).thenReturn(new AnalyticsQualityGate.QualityAssessment(false, List.of()));

        AnalyticsExecution execution = analyticsExecutionService.execute(query, true);
        assertThat(execution.getDegradeCode()).isEqualTo(AnalyticsDegradeCode.POLICY_EMPTY);
        assertThat(execution.getUserMessage()).contains("结果为空");
    }
}