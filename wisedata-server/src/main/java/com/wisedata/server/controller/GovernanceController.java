package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.entity.GovApproval;
import com.wisedata.core.governance.GovernanceService;
import com.wisedata.common.context.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/governance")
@RequiredArgsConstructor
public class GovernanceController {

    private final GovernanceService governanceService;

    @GetMapping("/approvals/pending")
    public R<List<GovApproval>> pending() {
        return R.ok(governanceService.pending());
    }

    @PostMapping("/approvals/{id}/decide")
    public R<GovApproval> decide(@PathVariable Long id,
                                 @RequestParam boolean approve,
                                 @RequestParam(required = false) String decidedBy,
                                 @RequestParam(required = false) String comment) {
        String actor = StringUtils.hasText(decidedBy) ? decidedBy
                : (UserContextHolder.currentUsername() != null ? UserContextHolder.currentUsername() : "admin");
        return R.ok(governanceService.decide(id, approve, actor, comment));
    }

    @GetMapping("/validate/metrics")
    public R<Map<String, Object>> validate() {
        return R.ok(governanceService.validateMetrics());
    }
}