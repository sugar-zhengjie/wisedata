package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.analytics.MandatoryFilterService;
import com.wisedata.core.entity.BiMandatoryFilter;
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
@RequestMapping("/api/bi/mandatory-filters")
@RequiredArgsConstructor
public class BiMandatoryFilterController {

    private final MandatoryFilterService mandatoryFilterService;

    @GetMapping
    public R<List<BiMandatoryFilter>> list(@RequestParam(required = false) Long datasetId) {
        return R.ok(mandatoryFilterService.list(datasetId));
    }

    @PostMapping
    public R<BiMandatoryFilter> save(@RequestBody BiMandatoryFilter row) {
        return R.ok(mandatoryFilterService.save(row));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        mandatoryFilterService.delete(id);
        return R.ok();
    }
}