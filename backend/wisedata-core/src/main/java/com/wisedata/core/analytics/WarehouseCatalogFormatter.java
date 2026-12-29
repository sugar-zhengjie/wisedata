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

    /**
     * DataAgent 对齐：catalog 仅包含 Schema 召回 Top-N（带 recallScore/rank），无召回时不展开全库。
     */
    public String formatRecalledTables(String question, List<AskEvidencePack.TableRef> recalled) {
        return formatForQuestion(question, recalled, analyticsProperties.getAskCatalogTopN());
    }

    /** @deprecated 探索链全库 catalog；问数 v2 请用 {@link #formatRecalledTables} */
    public String formatForQuestion(String question, Set<Long> preferredDatasetIds) {
        List<AskEvidencePack.TableRef> refs = new ArrayList<>();
        if (preferredDatasetIds != null) {
            for (Long id : preferredDatasetIds) {
                if (id != null) {
                    refs.add(AskEvidencePack.TableRef.builder().datasetId(id).build());
                }
            }
        }
        return formatForQuestion(question, refs, analyticsProperties.getAskEvidenceMaxTables());
    }

    private String formatForQuestion(String question, List<AskEvidencePack.TableRef> recalled, int maxTables) {
        StringBuilder sb = new StringBuilder();
        sb.append("Schema 召回（按相关度排序，规划时请优先 rank=1；多表可用 patient_id/subject_id 关联）：\n");
        if (recalled != null) {
            for (AskEvidencePack.TableRef ref : recalled) {
                if (ref.getRecallRank() != null || ref.getRecallScore() != null) {
                    sb.append("- rank=").append(ref.getRecallRank() == null ? "?" : ref.getRecallRank())
                            .append(" score=")
                            .append(ref.getRecallScore() == null ? "0" : String.format("%.4f", ref.getRecallScore()))
                            .append(" code=").append(ref.getDatasetCode()).append(" id=").append(ref.getDatasetId())
                            .append('\n');
                }
            }
        }
        List<SemMetric> metrics = semanticService.listPublishedMetrics();
        if (!metrics.isEmpty()) {
            sb.append("\n已发布指标（节选）：\n");
            metrics.stream().limit(12).forEach(m ->
                    sb.append("- ").append(m.getName()).append(" (").append(m.getCode()).append(")\n"));
        }
        List<SemDimension> dims = semanticService.listDimensions(null);
        if (!dims.isEmpty()) {
            sb.append("已发布维度（节选）：\n");
            dims.stream().limit(12).forEach(d ->
                    sb.append("- ").append(d.getName()).append("\n"));
        }
        int maxCols = analyticsProperties.getAskEvidenceMaxColumnsPerTable();
        List<DsDataset> ordered = resolveDatasets(recalled, maxTables);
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
            Double score = scoreForDataset(recalled, ds.getId());
            Integer rank = rankForDataset(recalled, ds.getId());
            sb.append("\n表 ").append(ds.getCode())
                    .append(" id=").append(ds.getId())
                    .append(" layer=").append(ds.getLayer() == null ? "" : ds.getLayer())
                    .append(" sql_from_table=").append(warehouseTable);
            if (rank != null) {
                sb.append(" recall_rank=").append(rank);
            }
            if (score != null) {
                sb.append(" recall_score=").append(String.format("%.4f", score));
            }
            sb.append("\n");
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

    private static Double scoreForDataset(List<AskEvidencePack.TableRef> recalled, Long datasetId) {
        if (recalled == null || datasetId == null) {
            return null;
        }
        for (AskEvidencePack.TableRef ref : recalled) {
            if (datasetId.equals(ref.getDatasetId())) {
                return ref.getRecallScore();
            }
        }
        return null;
    }

    private static Integer rankForDataset(List<AskEvidencePack.TableRef> recalled, Long datasetId) {
        if (recalled == null || datasetId == null) {
            return null;
        }
        for (AskEvidencePack.TableRef ref : recalled) {
            if (datasetId.equals(ref.getDatasetId())) {
                return ref.getRecallRank();
            }
        }
        return null;
    }

    private List<DsDataset> resolveDatasets(List<AskEvidencePack.TableRef> recalled, int maxTables) {
        List<DsDataset> ordered = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>();
        if (recalled != null) {
            int n = 0;
            for (AskEvidencePack.TableRef ref : recalled) {
                if (ref.getDatasetId() == null || !seen.add(ref.getDatasetId())) {
                    continue;
                }
                DsDataset ds = datasetService.getById(ref.getDatasetId());
                if (ds != null) {
                    ordered.add(ds);
                    n++;
                }
                if (n >= maxTables) {
                    return ordered;
                }
            }
        }
        if (!ordered.isEmpty()) {
            return ordered;
        }
        for (DsDataset ds : datasetService.listWarehouseSemantic()) {
            if (seen.add(ds.getId())) {
                ordered.add(ds);
            }
            if (ordered.size() >= maxTables) {
                break;
            }
        }
        return ordered;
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