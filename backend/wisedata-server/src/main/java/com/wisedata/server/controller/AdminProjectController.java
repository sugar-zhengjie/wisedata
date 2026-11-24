package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.auth.ProjectAuthorizationService;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.mapper.PlatformProjectMapper;
import com.wisedata.core.project.PlatformProjectService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/projects")
@RequiredArgsConstructor
public class AdminProjectController {

    private final PlatformProjectService platformProjectService;
    private final ProjectAuthorizationService projectAuthorizationService;
    private final PlatformProjectMapper projectMapper;

    @GetMapping
    public R<List<PlatformProject>> listAll() {
        projectAuthorizationService.assertPlatformAdmin();
        return R.ok(projectMapper.selectList(new LambdaQueryWrapper<PlatformProject>().orderByAsc(PlatformProject::getId)));
    }

    @PostMapping
    public R<PlatformProject> create(@RequestBody Map<String, String> body) {
        projectAuthorizationService.assertPlatformAdmin();
        return R.ok(platformProjectService.create(body.get("code"), body.get("name"), body.get("remark")));
    }

    @PutMapping("/{id}")
    public R<PlatformProject> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        projectAuthorizationService.assertPlatformAdmin();
        PlatformProject p = platformProjectService.requireById(id);
        if (body.get("name") != null) {
            p.setName(String.valueOf(body.get("name")));
        }
        if (body.get("remark") != null) {
            p.setRemark(String.valueOf(body.get("remark")));
        }
        if (body.containsKey("enabled")) {
            p.setEnabled(Boolean.TRUE.equals(body.get("enabled")));
        }
        p.setUpdatedAt(LocalDateTime.now());
        projectMapper.updateById(p);
        return R.ok(p);
    }
}