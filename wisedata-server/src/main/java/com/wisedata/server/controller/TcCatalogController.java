package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.catalog.TcCatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/tc-catalog")
@RequiredArgsConstructor
public class TcCatalogController {

    private final TcCatalogService tcCatalogService;

    @GetMapping("/overview")
    public R<Map<String, Object>> overview() {
        return R.ok(tcCatalogService.overview());
    }

    @GetMapping("/lineage/graph")
    public R<Map<String, Object>> lineageGraph() {
        return R.ok(tcCatalogService.lineageGraph());
    }
}