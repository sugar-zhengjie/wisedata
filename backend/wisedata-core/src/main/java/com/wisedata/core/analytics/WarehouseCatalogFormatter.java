package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.entity.SemDimension;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.semantic.SemanticService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class WarehouseCatalogFormatter {

    private final AnalyticsProperties analyticsProperties;
    private final DatasetService datasetService;
    private final SemanticService semanticService;
    private final AnalyticsRetrievalService retrievalService;

    public String formatForQuestion(String question, Set<Long> preferredDatasetIds) {
        StringBuilder sb = new StringBuilder();
        List<SemMetric> metrics = semanticService.listPublishedMetrics();
        if (!metrics.isEmpty()) {
            sb.append("已发布指标（节选）：\n");
            metrics.stream().limit(12).forEach(m ->
                    sb.append("- ").append(m.getName()).append(" (").append(m.getCode()).append(")\n"));
        }
        List<SemDimension> dims = semanticService.listDimensions(null);
        if (!dims.isEmpty()) {
            sb.append("已发布维度（节选）：\n");
            dims.stream().limit(12).forEach(d ->
                    sb.append("- ").append(d.getName()).append("\n"));
        }
        int maxTables = analyticsProperties.getAskEvidenceMaxTables();
        int maxCols = analyticsProperties.getAskEvidenceMaxColumnsPerTable();
        List<DsDataset> warehouse = datasetService.listWarehouseSemantic();
        Set<Long> prefer = preferredDatasetIds == null ? Set.of() : preferredDatasetIds;
        List<DsDataset> ordered = new ArrayList<>();
        for (DsDataset ds : warehouse) {
            if (prefer.contains(ds.getId())) {
                ordered.add(ds);
            }
        }
        for (DsDataset ds : warehouse) {
            if (!prefer.contains(ds.getId())) {
                ordered.add(ds);
            }
        }
        int tables = 0;
        for (DsDataset ds : ordered) {
            if (tables >= maxTables) {
                break;
            }
            List<DsDatasetColumn> cols = datasetService.listColumnsForAnalytics(ds.getId());
            if (cols.isEmpty()) {
                continue;
            }
            String warehouseTable = datasetService.resolveWarehouseTable(ds);
            sb.append("\n表 ").append(ds.getCode())
                    .append(" id=").append(ds.getId())
                    .append(" layer=").append(ds.getLayer() == null ? "" : ds.getLayer())
                    .append(" sql_from_table=").append(warehouseTable)
                    .append("\n");
            List<String> retrieved = retrievalService.schemaCandidates(
                    question, ds.getId(), analyticsProperties.getRetrievalTopK());
            Set<String> highlight = retrieved == null ? Set.of() : Set.copyOf(retrieved);
            int colCount = 0;
            for (DsDatasetColumn c : cols) {
                if (colCount >= maxCols) {
                    sb.append(" ...\n");
                    break;
                }
                String name = c.getColumnName();
                if (name == null) {
                    continue;
                }
                sb.append("  - ").append(name);
                if (highlight.stream().anyMatch(h -> h.equalsIgnoreCase(name))) {
                    sb.append(" *");
                }
                if (c.getColumnComment() != null && !c.getColumnComment().isBlank()) {
                    sb.append(" # ").append(c.getColumnComment().trim());
                }
                sb.append("\n");
                colCount++;
            }
            tables++;
        }
        return sb.toString();
    }

    public Set<Long> datasetIdsFromTables(List<AskEvidencePack.TableRef> tables) {
        Set<Long> ids = new LinkedHashSet<>();
        if (tables != null) {
            for (AskEvidencePack.TableRef ref : tables) {
                if (ref.getDatasetId() != null) {
                    ids.add(ref.getDatasetId());
                }
            }
        }
        return ids;
    }
}