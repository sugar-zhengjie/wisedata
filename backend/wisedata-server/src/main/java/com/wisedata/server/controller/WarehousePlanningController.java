package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.entity.DwBusinessProcess;
import com.wisedata.core.entity.DwDataDomain;
import com.wisedata.core.warehouse.WarehousePlanningService;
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
import java.util.Map;

@RestController
@RequestMapping("/api/warehouse/planning")
@RequiredArgsConstructor
public class WarehousePlanningController {

    private final WarehousePlanningService planningService;

    @GetMapping("/domains")
    public R<List<DwDataDomain>> domains() {
        return R.ok(planningService.listDomains());
    }

    @PostMapping("/domains")
    public R<DwDataDomain> saveDomain(@RequestBody DwDataDomain row) {
        return R.ok(planningService.saveDomain(row));
    }

    @DeleteMapping("/domains/{id}")
    public R<Void> deleteDomain(@PathVariable Long id) {
        planningService.deleteDomain(id);
        return R.ok();
    }

    @GetMapping("/processes")
    public R<List<DwBusinessProcess>> processes(@RequestParam(required = false) Long domainId) {
        return R.ok(planningService.listProcesses(domainId));
    }

    @PostMapping("/processes")
    public R<DwBusinessProcess> saveProcess(@RequestBody DwBusinessProcess row) {
        return R.ok(planningService.saveProcess(row));
    }

    @DeleteMapping("/processes/{id}")
    public R<Void> deleteProcess(@PathVariable Long id) {
        planningService.deleteProcess(id);
        return R.ok();
    }

    @GetMapping("/matrix")
    public R<Map<String, Object>> matrix() {
        return R.ok(planningService.planningMatrix());
    }
}