package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.analytics.RowPolicyService;
import com.wisedata.core.entity.BiRowPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/bi/row-policies")
@RequiredArgsConstructor
public class BiRowPolicyController {

    private final RowPolicyService rowPolicyService;

    @GetMapping
    public R<List<BiRowPolicy>> list(@RequestParam(required = false) Long datasetId) {
        return R.ok(rowPolicyService.list(datasetId));
    }

    @PostMapping
    public R<BiRowPolicy> save(@RequestBody BiRowPolicy policy) {
        return R.ok(rowPolicyService.save(policy));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        rowPolicyService.delete(id);
        return R.ok();
    }
}
