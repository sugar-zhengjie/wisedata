package com.wisedata.harness.knowledge;

import com.wisedata.common.workflow.WorkflowTraceContext;
import com.wisedata.common.workflow.WorkflowTraceRecorder;
import com.wisedata.harness.persistence.HarnessSop;
import com.wisedata.harness.persistence.HarnessSopMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.core.knowledge.BusinessKnowledgeService;
import com.wisedata.core.knowledge.HybridKnowledgeRetriever;
import com.wisedata.core.mapper.CatVolumeMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.common.enums.SemanticStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
@Service
@RequiredArgsConstructor
public class HarnessKnowledgeService {

    private final HarnessSopMapper sopMapper;
    private final SemMetricMapper semMetricMapper;
    private final CatVolumeMapper volumeMapper;
    private final BusinessKnowledgeService businessKnowledgeService;
    private final HybridKnowledgeRetriever hybridKnowledgeRetriever;
    private final ObjectProvider<WorkflowTraceRecorder> workflowTraceRecorder;

    public Map<String, Object> buildKnowledgePack(String sessionKey, String userMessage, String lineOfBusiness,
                                                  String ragSearchQuery) {
        Map<String, Object> pack = new HashMap<>();
        List<HarnessSop> sops = sopMapper.selectList(new LambdaQueryWrapper<HarnessSop>()
                .eq(HarnessSop::getEnabled, true)
                .last("LIMIT 20"));
        pack.put("sops", sops.stream().map(s -> Map.of(
                "code", s.getCode(),
                "title", s.getTitle(),
                "content", s.getContent()
        )).toList());
        long publishedMetrics = semMetricMapper.selectCount(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getStatus, SemanticStatus.PUBLISHED.name()));
        pack.put("publishedMetricCount", publishedMetrics);
        pack.put("volumeCount", volumeMapper.selectCount(null));
        String ragQuery = ragSearchQuery != null && !ragSearchQuery.isBlank() ? ragSearchQuery : userMessage;
        if (ragQuery != null && !ragQuery.isBlank()) {
            try {
                WorkflowTraceRecorder trace = workflowTraceRecorder.getIfAvailable();
                String packSpan = null;
                if (trace != null && sessionKey != null) {
                    packSpan = trace.openSpan(sessionKey, "knowledge_pack", "Knowledge Pack",
                            WorkflowTraceContext.currentParentId(), Map.of("lob", lineOfBusiness));
                }
                WorkflowTraceContext.setAttribute("traceSource", "knowledge_pack");
                var ranked = hybridKnowledgeRetriever.retrieve(ragQuery, null, null);
                pack.put("ragSummaries", ranked.stream()
                        .map(HybridKnowledgeRetriever.RankedChunk::getSummary)
                        .limit(8)
                        .toList());
                var terms = businessKnowledgeService.searchForContext(ragQuery, 5, null);
                pack.put("termSnippets", terms.stream().map(d -> d.getText()).limit(5).toList());
                if (trace != null && sessionKey != null && packSpan != null) {
                    trace.closeSpan(sessionKey, packSpan, "success",
                            ranked.size() + " 条 RAG · " + (terms != null ? terms.size() : 0) + " 条术语",
                            Map.of("ragCount", ranked.size()));
                }
            } catch (Exception ignored) {
            }
        }
        return pack;
    }

    public List<HarnessSop> listSops() {
        return sopMapper.selectList(new LambdaQueryWrapper<HarnessSop>().orderByDesc(HarnessSop::getId));
    }

    public HarnessSop saveSop(HarnessSop sop) {
        if (sop.getId() == null) {
            sopMapper.insert(sop);
        } else {
            sopMapper.updateById(sop);
        }
        return sop;
    }
}