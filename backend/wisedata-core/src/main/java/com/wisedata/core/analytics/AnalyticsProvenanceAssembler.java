package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsProvenance;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.CompileOutcome;
import com.wisedata.core.analytics.dto.SlotFillResult;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.semantic.osi.SemanticModelCompiler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AnalyticsProvenanceAssembler {

    private final DatasetService datasetService;
    private final SemanticModelCompiler semanticModelCompiler;

    public AnalyticsProvenance fromPlan(SlotFillResult fill, AnalyticsAskPreflightService.PreflightResult dq) {
        AnalyticsProvenance p = new AnalyticsProvenance();
        if (fill != null) {
            p.setVerifiedMatch(fill.getVerifiedMatch());
            p.setTermHits(fill.getTermHits());
            p.setSchemaCandidatesUsed(fill.getSchemaCandidatesUsed());
        }
        if (dq != null) {
            p.setDqStatus(dq.status());
            p.setDqMessages(dq.messages());
        }
        AnalyticsQuery q = fill == null ? null : fill.getQuery();
        if (q != null) {
            fillQueryMeta(p, q);
        }
        return p;
    }

    public void enrich(AnalyticsExecution execution, CompileOutcome outcome) {
        AnalyticsProvenance p = execution.getProvenance();
        if (p == null) {
            p = new AnalyticsProvenance();
            execution.setProvenance(p);
        }
        if (execution.getQuery() != null) {
            fillQueryMeta(p, execution.getQuery());
        }
        if (outcome != null) {
            p.setRowPoliciesApplied(outcome.isRowPoliciesApplied());
            p.setMandatoryFilterApplied(outcome.isMandatoryFilterApplied());
            execution.setMandatoryFilterApplied(outcome.isMandatoryFilterApplied());
            execution.setRowPoliciesApplied(outcome.isRowPoliciesApplied());
            if (outcome.isOk() && outcome.getSql() != null) {
                p.setCompiledSql(outcome.getSql());
            }
        }
        if (execution.getQuery() != null) {
            p.setDerivedDatasetCode(execution.getQuery().getDerivedDatasetCode());
        }
    }

    public void enrichMetricExpression(AnalyticsProvenance p, SemMetric surface) {
        if (p == null || surface == null) {
            return;
        }
        p.setExpressionKind(surface.getExpressionKind());
        p.setMetricDependencies(semanticModelCompiler.metricDependencyCodes(surface));
    }

    private void fillQueryMeta(AnalyticsProvenance p, AnalyticsQuery q) {
        p.setMetricId(q.getMetricId());
        p.setMetricCode(q.getMetricCode());
        p.setMetricName(q.getMetricName());
        p.setDatasetId(q.getDatasetId());
        p.setDimensions(q.getDimensions());
        p.setFilters(q.getFilters());
        p.setTimeColumn(q.getTimeColumn());
        p.setTimeGrain(q.getTimeGrain());
        p.setTimeStart(q.getTimeStart());
        p.setTimeEnd(q.getTimeEnd());
        if (q.getDatasetId() != null) {
            DsDataset ds = datasetService.getById(q.getDatasetId());
            if (ds != null) {
                p.setDatasetCode(ds.getCode());
                p.setDatasetName(ds.getName());
                p.setWarehouseTable(ds.getStorageRef());
            }
        }
    }
}