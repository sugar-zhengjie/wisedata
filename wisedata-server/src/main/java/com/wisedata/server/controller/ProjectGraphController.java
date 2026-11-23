package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.graph.ProjectGraphService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/graphs")
@RequiredArgsConstructor
public class ProjectGraphController {

    private final ProjectGraphService projectGraphService;

    @GetMapping("/ods-semantic")
    public R<Map<String, Object>> odsSemantic() {
        return R.ok(projectGraphService.odsSemanticGraph());
    }

    @GetMapping("/lineage")
    public R<Map<String, Object>> lineage() {
        return R.ok(projectGraphService.lineageGraph());
    }
}