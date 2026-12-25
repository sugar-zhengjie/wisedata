package com.wisedata.server.controller;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.harness.persistence.HarnessHumanConfirm;
import com.wisedata.harness.persistence.HarnessHumanConfirmMapper;
import com.wisedata.harness.security.OwaspLlmComplianceService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/security")
@RequiredArgsConstructor
public class AgentSecurityController {

    private final OwaspLlmComplianceService owaspLlmComplianceService;
    private final HarnessHumanConfirmMapper confirmMapper;

    @GetMapping("/owasp-llm")
    public R<List<Map<String, Object>>> owaspMatrix() {
        return R.ok(owaspLlmComplianceService.coverageMatrix());
    }

    @GetMapping("/confirmations/pending")
    public R<PageResult<HarnessHumanConfirm>> pending(@RequestParam(defaultValue = "1") Long page,
                                                      @RequestParam(defaultValue = "20") Long size) {
        return R.ok(MapperPage.select(confirmMapper, new LambdaQueryWrapper<HarnessHumanConfirm>()
                .eq(HarnessHumanConfirm::getStatus, "PENDING")
                .orderByDesc(HarnessHumanConfirm::getId), PageQuery.of(page, size)));
    }

    @PostMapping("/confirmations/{id}/decide")
    public R<HarnessHumanConfirm> decide(@PathVariable Long id, @RequestParam boolean approve) {
        HarnessHumanConfirm c = confirmMapper.selectById(id);
        if (c == null) {
            return R.fail("not found");
        }
        c.setStatus(approve ? "APPROVED" : "REJECTED");
        c.setDecidedAt(LocalDateTime.now());
        confirmMapper.updateById(c);
        return R.ok(c);
    }
}