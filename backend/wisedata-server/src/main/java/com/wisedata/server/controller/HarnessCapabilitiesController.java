package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.harness.eval.EvalMetricsService;
import com.wisedata.harness.knowledge.HarnessKnowledgeService;
import com.wisedata.harness.memory.MemoryService;
import com.wisedata.harness.persistence.HarnessSop;
import com.wisedata.core.knowledge.HybridKnowledgeRetriever;
import com.wisedata.harness.eval.GoldenEvalRunner;
import com.wisedata.harness.security.SupplyChainReporter;
import com.wisedata.harness.orchestration.HarnessDispatchCorrelation;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.skill.SkillRegistry;
import com.wisedata.harness.workflow.WorkflowTraceService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/harness")
@RequiredArgsConstructor
public class HarnessCapabilitiesController {

    private final HarnessKnowledgeService knowledgeService;
    private final SkillRegistry skillRegistry;
    private final MemoryService memoryService;
    private final EvalMetricsService evalMetricsService;
    private final GoldenEvalRunner goldenEvalRunner;
    private final SupplyChainReporter supplyChainReporter;
    private final HybridKnowledgeRetriever hybridKnowledgeRetriever;
    private final WorkflowTraceService workflowTraceService;
    private final HarnessSessionService harnessSessionService;

    @GetMapping("/sessions/{sessionKey}/trace")
    public R<Map<String, Object>> sessionTrace(@PathVariable String sessionKey) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("trace", workflowTraceService.trace(sessionKey));
        out.put("correlationId", harnessSessionService.getSlots(sessionKey)
                .get(HarnessDispatchCorrelation.SLOT_DISPATCH_CORRELATION_ID));
        return R.ok(out);
    }

    @GetMapping("/knowledge/sops")
    public R<?> listSops() {
        return R.ok(knowledgeService.listSops());
    }

    @PostMapping("/knowledge/sops")
    public R<HarnessSop> saveSop(@RequestBody HarnessSop sop) {
        return R.ok(knowledgeService.saveSop(sop));
    }

    @GetMapping("/skills")
    public R<?> skills(@RequestParam(required = false) String lineOfBusiness) {
        return lineOfBusiness == null ? R.ok(skillRegistry.listAll()) : R.ok(skillRegistry.byLineOfBusiness(lineOfBusiness));
    }

    @GetMapping("/memory")
    public R<?> memory(@RequestParam String principalId) {
        return R.ok(memoryService.list(principalId));
    }

    @PostMapping("/memory")
    public R<Void> remember(@RequestParam String principalId,
                            @RequestParam String key,
                            @RequestParam String value,
                            @RequestParam(required = false) String sessionId) {
        memoryService.remember(principalId, key, value, sessionId);
        return R.ok();
    }

    @GetMapping("/eval/summary")
    public R<Map<String, Object>> evalSummary(@RequestParam(defaultValue = "100") int limit) {
        return R.ok(evalMetricsService.summary(limit));
    }

    @PostMapping("/eval/golden/run")
    public R<Map<String, Object>> runGolden() {
        return R.ok(goldenEvalRunner.run());
    }

    @GetMapping("/security/supply-chain")
    public R<Map<String, String>> supplyChain() {
        return R.ok(supplyChainReporter.billOfMaterials());
    }

    @GetMapping("/rag/debug")
    public R<?> ragDebug(@RequestParam String query) {
        return R.ok(hybridKnowledgeRetriever.retrieve(query, null, null));
    }
}