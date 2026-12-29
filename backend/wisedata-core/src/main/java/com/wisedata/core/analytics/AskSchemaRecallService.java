package com.wisedata.core.analytics;

import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.knowledge.SchemaVectorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class AskSchemaRecallService {

    private static final Pattern FIELD_IN_DOC = Pattern.compile("字段:([\\w\\u4e00-\\u9fff]+)");

    private final AnalyticsProperties analyticsProperties;
    private final SchemaVectorService schemaVectorService;
    private final DatasetService datasetService;

    public SchemaRecallResult recall(String query) {
        if (!StringUtils.hasText(query)) {
            return new SchemaRecallResult(List.of(), List.of());
        }
        int topK = Math.max(3, analyticsProperties.getAskEvidenceTopK());
        List<Document> docs;
        try {
            docs = schemaVectorService.search(query.trim(), topK);
        } catch (Exception e) {
            log.warn("问数 schema 向量召回已跳过（请在项目模型配置中检查默认 EMBEDDING 的 provider/baseUrl/模型名，"
                    + "并在控制台对该配置执行「连通性测试」）: {}", rootMessage(e));
            return new SchemaRecallResult(List.of(), List.of());
        }
        Set<Long> allowed = new LinkedHashSet<>();
        for (DsDataset ds : datasetService.listWarehouseSemantic()) {
            if (DatasetLayer.isWarehouseSemanticLayer(ds.getLayer())) {
                allowed.add(ds.getId());
            }
        }
        Map<Long, Double> tableScores = new LinkedHashMap<>();
        Map<Long, AskEvidencePack.TableRef> tableMeta = new LinkedHashMap<>();
        List<String> columns = new ArrayList<>();
        Set<String> colSeen = new LinkedHashSet<>();
        int rrfK = 60;
        for (int i = 0; i < docs.size(); i++) {
            Document doc = docs.get(i);
            if (doc == null || doc.getMetadata() == null) {
                continue;
            }
            Long datasetId = parseDatasetId(doc.getMetadata().get("datasetId"));
            if (datasetId == null || !allowed.contains(datasetId)) {
                continue;
            }
            double rrf = 1.0 / (rrfK + i + 1);
            tableScores.merge(datasetId, rrf, Double::sum);
            if (!tableMeta.containsKey(datasetId)) {
                DsDataset ds = datasetService.getById(datasetId);
                if (ds == null) {
                    continue;
                }
                tableMeta.put(datasetId, AskEvidencePack.TableRef.builder()
                        .datasetId(datasetId)
                        .datasetCode(ds.getCode())
                        .storageRef(ds.getStorageRef())
                        .layer(ds.getLayer())
                        .build());
            }
            String col = extractColumn(doc.getText());
            if (col != null && colSeen.add(datasetId + ":" + col.toLowerCase(Locale.ROOT))) {
                columns.add(col);
            }
        }
        List<AskEvidencePack.TableRef> ranked = tableScores.entrySet().stream()
                .sorted((a, b) -> Double.compare(b.getValue(), a.getValue()))
                .map(e -> {
                    AskEvidencePack.TableRef base = tableMeta.get(e.getKey());
                    if (base == null) {
                        return null;
                    }
                    return AskEvidencePack.TableRef.builder()
                            .datasetId(base.getDatasetId())
                            .datasetCode(base.getDatasetCode())
                            .storageRef(base.getStorageRef())
                            .layer(base.getLayer())
                            .recallScore(e.getValue())
                            .build();
                })
                .filter(java.util.Objects::nonNull)
                .toList();
        List<AskEvidencePack.TableRef> withRank = new ArrayList<>();
        int rank = 1;
        for (AskEvidencePack.TableRef ref : ranked) {
            withRank.add(AskEvidencePack.TableRef.builder()
                    .datasetId(ref.getDatasetId())
                    .datasetCode(ref.getDatasetCode())
                    .storageRef(ref.getStorageRef())
                    .layer(ref.getLayer())
                    .recallScore(ref.getRecallScore())
                    .recallRank(rank++)
                    .build());
        }
        return new SchemaRecallResult(withRank, columns);
    }

    private static Long parseDatasetId(Object raw) {
        if (raw instanceof Number n) {
            return n.longValue();
        }
        if (raw != null) {
            try {
                return Long.parseLong(raw.toString());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static String extractColumn(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = FIELD_IN_DOC.matcher(text);
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }

    public record SchemaRecallResult(List<AskEvidencePack.TableRef> tables, List<String> columnNames) {
    }

    private static String rootMessage(Throwable e) {
        Throwable cur = e;
        String best = e.getMessage();
        while (cur != null) {
            if (StringUtils.hasText(cur.getMessage())) {
                best = cur.getMessage();
            }
            cur = cur.getCause();
        }
        return best == null ? e.getClass().getSimpleName() : best;
    }
}