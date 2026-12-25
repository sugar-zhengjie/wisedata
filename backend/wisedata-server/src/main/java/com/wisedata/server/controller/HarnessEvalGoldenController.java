package com.wisedata.server.controller;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.harness.eval.HarnessEvalGoldenService;
import com.wisedata.harness.persistence.HarnessEvalGolden;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/harness/eval/golden")
@RequiredArgsConstructor
public class HarnessEvalGoldenController {

    private final HarnessEvalGoldenService goldenService;

    @GetMapping
    public R<PageResult<HarnessEvalGolden>> page(@RequestParam(defaultValue = "1") Long page,
                                                   @RequestParam(defaultValue = "20") Long size) {
        return R.ok(goldenService.page(PageQuery.of(page, size)));
    }

    @PostMapping
    public R<HarnessEvalGolden> save(@RequestBody HarnessEvalGolden body) {
        return R.ok(goldenService.save(body));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        goldenService.delete(id);
        return R.ok();
    }

    @PostMapping("/from-verified/{verifiedId}")
    public R<HarnessEvalGolden> fromVerified(@PathVariable Long verifiedId) {
        return R.ok(goldenService.createFromVerified(verifiedId));
    }
}