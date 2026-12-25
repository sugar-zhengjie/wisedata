package com.wisedata.core.analytics;

import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.knowledge.SchemaVectorService;
import lombok.RequiredArgsConstructor;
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
        List<Document> docs = schemaVectorService.search(query.trim(), topK);
        Set<Long> allowed = new LinkedHashSet<>();
        for (DsDataset ds : datasetService.listWarehouseSemantic()) {
            if (DatasetLayer.isWarehouseSemanticLayer(ds.getLayer())) {
                allowed.add(ds.getId());
            }
        }
        Map<Long, AskEvidencePack.TableRef> tables = new LinkedHashMap<>();
        List<String> columns = new ArrayList<>();
        Set<String> colSeen = new LinkedHashSet<>();
        for (Document doc : docs) {
            if (doc == null || doc.getMetadata() == null) {
                continue;
            }
            Long datasetId = parseDatasetId(doc.getMetadata().get("datasetId"));
            if (datasetId == null || !allowed.contains(datasetId)) {
                continue;
            }
            DsDataset ds = datasetService.getById(datasetId);
            if (ds == null) {
                continue;
            }
            tables.putIfAbsent(datasetId, AskEvidencePack.TableRef.builder()
                    .datasetId(datasetId)
                    .datasetCode(ds.getCode())
                    .storageRef(ds.getStorageRef())
                    .layer(ds.getLayer())
                    .build());
            String col = extractColumn(doc.getText());
            if (col != null && colSeen.add(datasetId + ":" + col.toLowerCase(Locale.ROOT))) {
                columns.add(col);
            }
        }
        return new SchemaRecallResult(new ArrayList<>(tables.values()), columns);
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
}