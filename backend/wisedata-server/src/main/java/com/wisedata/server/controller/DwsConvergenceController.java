package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.server.warehouse.DwsConvergenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/warehouse/dws-convergence")
@RequiredArgsConstructor
public class DwsConvergenceController {

    private final DwsConvergenceService dwsConvergenceService;

    @PostMapping("/plan")
    public R<Map<String, Object>> plan(@RequestBody DwsConvergenceService.ConvergenceRequest request) {
        return R.ok(dwsConvergenceService.plan(request));
    }

    @PostMapping("/apply")
    public R<Map<String, Object>> apply(@RequestBody DwsConvergenceService.ConvergenceRequest request) {
        return R.ok(dwsConvergenceService.apply(request));
    }
}