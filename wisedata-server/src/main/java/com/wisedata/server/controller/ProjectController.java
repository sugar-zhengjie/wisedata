package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.project.PlatformProjectService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
@RestController
@RequestMapping("/api/projects")
@RequiredArgsConstructor
public class ProjectController {

    private final PlatformProjectService platformProjectService;

    @GetMapping
    public R<List<PlatformProject>> list() {
        return R.ok(platformProjectService.listEnabled());
    }

    @GetMapping("/{id}")
    public R<PlatformProject> get(@PathVariable Long id) {
        return R.ok(platformProjectService.requireById(id));
    }

}