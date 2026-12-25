package com.wisedata.core.analytics;

import com.wisedata.common.enums.VectorType;
import com.wisedata.core.analytics.dto.AnalyticsProvenance;
import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.knowledge.HybridKnowledgeRetriever;
import com.wisedata.core.model.AiModelRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AskEvidencePackBuilder {

    private final AnalyticsProperties analyticsProperties;
    private final AskSchemaRecallService schemaRecallService;
    private final TermResolutionService termResolutionService;
    private final AnalyticsRetrievalService retrievalService;
    private final HybridKnowledgeRetriever hybridKnowledgeRetriever;
    private final WarehouseCatalogFormatter catalogFormatter;
    private final AiModelRegistry aiModelRegistry;

    public AskEvidencePack build(String question) {
        AskExploreTraceLog.pipeline("evidence", "start questionLen=" + (question == null ? 0 : question.length()));
        if (!StringUtils.hasText(question)) {
            return AskEvidencePack.empty(question);
        }
        String retrievalQuery = rewriteQueryIfEnabled(question);
        AskSchemaRecallService.SchemaRecallResult schema = schemaRecallService.recall(retrievalQuery);
        List<AnalyticsProvenance.TermHit> termHits = new ArrayList<>(termResolutionService.resolve(question));
        List<AnalyticsSlotFiller.MetricHint> metricHints = retrievalService.metricCandidates(
                retrievalQuery, analyticsProperties.getRetrievalTopK());
        String evidenceSnippets = hybridSnippets(retrievalQuery);
        Set<Long> preferIds = new LinkedHashSet<>();
        for (AskEvidencePack.TableRef ref : schema.tables()) {
            if (ref.getDatasetId() != null) {
                preferIds.add(ref.getDatasetId());
            }
        }
        String catalog = catalogFormatter.formatForQuestion(retrievalQuery, preferIds);
        AskEvidencePack pack = AskEvidencePack.builder()
                .originalQuestion(question)
                .standaloneQuery(retrievalQuery)
                .tables(schema.tables())
                .columnNames(schema.columnNames())
                .termHits(termHits)
                .metricHints(metricHints)
                .catalogText(catalog)
                .evidenceSnippets(evidenceSnippets)
                .build();
        AskExploreTraceLog.pipeline("evidence", "done tables=" + pack.getTables().size()
                + " columns=" + pack.getColumnNames().size()
                + " terms=" + pack.getTermHits().size()
                + " metrics=" + pack.getMetricHints().size());
        return pack;
    }

    private String rewriteQueryIfEnabled(String question) {
        if (!analyticsProperties.isAskEvidenceRewrite()) {
            return question.trim();
        }
        int timeoutSec = Math.max(5, analyticsProperties.getAskIntentTimeoutSeconds());
        String system = "将用户问题改写为独立的数仓检索问句（中文），只输出一行文本，不要解释。";
        try {
            String rewritten = CompletableFuture.supplyAsync(() -> aiModelRegistry.getChatModel()
                            .call(new Prompt(List.of(new SystemMessage(system), new UserMessage(question))))
                            .getResult().getOutput().getText())
                    .get(timeoutSec, TimeUnit.SECONDS);
            if (StringUtils.hasText(rewritten)) {
                AskExploreTraceLog.pipeline("evidence-rewrite", rewritten.trim());
                return rewritten.trim();
            }
        } catch (TimeoutException e) {
            log.warn("ask evidence query rewrite timeout");
        } catch (Exception e) {
            log.debug("ask evidence query rewrite skipped: {}", e.getMessage());
        }
        return question.trim();
    }

    private String hybridSnippets(String query) {
        try {
            List<HybridKnowledgeRetriever.RankedChunk> chunks = hybridKnowledgeRetriever.retrieve(
                    query, VectorType.BUSINESS_TERM.name(), Map.of());
            if (chunks.isEmpty()) {
                return "";
            }
            return chunks.stream()
                    .limit(6)
                    .map(c -> c.getContent() == null ? "" : c.getContent().trim())
                    .filter(StringUtils::hasText)
                    .collect(Collectors.joining("\n---\n"));
        } catch (Exception e) {
            log.debug("hybrid evidence skipped: {}", e.getMessage());
            return "";
        }
    }
}