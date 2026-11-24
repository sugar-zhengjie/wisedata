package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.semantic.UnityNl2SqlService;
import com.wisedata.core.semantic.UnityOntologyService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/unity")
@RequiredArgsConstructor
public class UnitySemanticsController {

    private final UnityOntologyService ontologyService;
    private final UnityNl2SqlService nl2SqlService;
    private final SemBindingMapper bindingMapper;

    @GetMapping("/ontology")
    public R<Map<String, Object>> ontology() {
        return R.ok(ontologyService.exportOntology());
    }

    @PostMapping("/nl2sql")
    public R<Map<String, Object>> nl2sql(@RequestBody Map<String, String> body) {
        return R.ok(nl2SqlService.translate(body.get("query")));
    }

    @GetMapping("/accuracy-estimate")
    public R<Map<String, Double>> accuracy() {
        return R.ok(Map.of(
                "withoutSemantics", ontologyService.estimateNl2SqlAccuracy(false),
                "withPublishedSemantics", ontologyService.estimateNl2SqlAccuracy(true)));
    }

    @PostMapping("/bindings")
    public R<SemBinding> saveBinding(@RequestBody SemBinding binding) {
        if (binding.getId() == null) {
            bindingMapper.insert(binding);
        } else {
            bindingMapper.updateById(binding);
        }
        return R.ok(binding);
    }
}