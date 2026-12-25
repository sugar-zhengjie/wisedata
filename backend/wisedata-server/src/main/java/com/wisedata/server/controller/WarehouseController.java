package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.warehouse.OdsToDwdShellService;
import com.wisedata.core.warehouse.WarehouseReuseService;
import com.wisedata.core.warehouse.dto.OdsToDwdShellBatchRequest;
import com.wisedata.core.warehouse.dto.OdsToDwdShellRequest;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.core.entity.DwDataDomain;
import com.wisedata.etl.flow.EtlFlowAiService;
import com.wisedata.etl.flow.dto.EtlAiDraftRequest;
import com.wisedata.server.warehouse.WarehouseAskService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/warehouse")
@RequiredArgsConstructor
public class WarehouseController {

    private final WarehouseReuseService warehouseReuseService;
    private final EtlFlowAiService etlFlowAiService;
    private final WarehouseAskService warehouseAskService;
    private final OdsToDwdShellService odsToDwdShellService;
    private final com.wisedata.core.knowledge.HybridKnowledgeRetriever hybridKnowledgeRetriever;

    @PostMapping("/plan")
    public R<WarehouseBuildPlan> plan(@RequestBody Map<String, String> body) {
        return R.ok(warehouseReuseService.plan(body.get("message")));
    }

    @PostMapping("/ask")
    public R<com.wisedata.harness.facade.AgentResponse> ask(@RequestBody Map<String, String> body) {
        return R.ok(warehouseAskService.handle(body.get("message"), body.getOrDefault("sessionId", "api")));
    }

    @PostMapping("/flows/draft-from-plan")
    public R<Object> draftFromPlan(@RequestBody Map<String, Object> body) {
        EtlAiDraftRequest req = new EtlAiDraftRequest();
        req.setMessage(String.valueOf(body.getOrDefault("message", "")));
        if (body.get("name") != null) {
            req.setName(String.valueOf(body.get("name")));
        }
        Object ids = body.get("inputDatasetIds");
        if (ids instanceof List<?> list) {
            req.setDatasetIds(list.stream()
                    .filter(Number.class::isInstance)
                    .map(n -> ((Number) n).longValue())
                    .toList());
        }
        return R.ok(etlFlowAiService.draftFromAi(req).getFlow());
    }

    @GetMapping("/rag/debug")
    public R<Object> ragDebug(@RequestParam String query) {
        return R.ok(hybridKnowledgeRetriever.retrieve(query, null, null));
    }

  /** 单条 ODS → DWD 逻辑壳（共用物理表 + 语义发现） */
    @PostMapping("/ods-to-dwd/shell")
    public R<com.wisedata.core.warehouse.dto.OdsToDwdShellResult> odsToDwdShell(
            @RequestBody OdsToDwdShellRequest body) {
        return R.ok(odsToDwdShellService.createShell(
                body.getOdsDatasetId(), body.getDwdCode(), body.getDomainId()));
    }

    /** 本项目全部 ODS 一键 DWD 壳（演示临床包：确保 clinical 域并回填 ODS） */
    @PostMapping("/ods-to-dwd/shell-all")
    public R<java.util.Map<String, Object>> odsToDwdShellAll(
            @RequestBody(required = false) OdsToDwdShellBatchRequest body) {
        return R.ok(odsToDwdShellService.createShellsForAllOds(body));
    }

    @PostMapping("/ods-to-dwd/ensure-domain")
    public R<DwDataDomain> ensureDomain(@RequestBody(required = false) OdsToDwdShellBatchRequest body) {
        OdsToDwdShellBatchRequest req = body != null ? body : new OdsToDwdShellBatchRequest();
        return R.ok(odsToDwdShellService.ensureDomain(req.getEnsureDomainCode(), req.getEnsureDomainName()));
    }
}