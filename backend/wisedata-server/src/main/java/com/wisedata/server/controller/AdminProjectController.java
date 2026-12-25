package com.wisedata.server.controller;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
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
    public R<PageResult<PlatformProject>> listAll(@RequestParam(defaultValue = "1") Long page,
                                                  @RequestParam(defaultValue = "20") Long size) {
        projectAuthorizationService.assertPlatformAdmin();
        return R.ok(platformProjectService.pageAll(PageQuery.of(page, size)));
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
        if (body.containsKey("etlAutoApprove")) {
            p.setEtlAutoApprove(Boolean.TRUE.equals(body.get("etlAutoApprove")));
        }
        p.setUpdatedAt(LocalDateTime.now());
        projectMapper.updateById(p);
        return R.ok(p);
    }
}