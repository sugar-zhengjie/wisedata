package com.wisedata.server.controller;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.project.PlatformProjectService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/projects")
@RequiredArgsConstructor
public class ProjectController {

    private final PlatformProjectService platformProjectService;

    @GetMapping
    public R<PageResult<PlatformProject>> list(@RequestParam(defaultValue = "1") Long page,
                                               @RequestParam(defaultValue = "20") Long size) {
        return R.ok(platformProjectService.pageEnabled(PageQuery.of(page, size)));
    }

    /** 当前请求上下文中的项目（含 etlAutoApprove 等开关）；须在 /{id} 之前声明，避免 current 被当成 id */
    @GetMapping("/current")
    public R<PlatformProject> current() {
        ProjectContext ctx = ProjectContextHolder.get();
        if (ctx == null || ctx.projectId() == null) {
            throw new BizException("未选择项目");
        }
        return R.ok(platformProjectService.requireById(ctx.projectId()));
    }

    @GetMapping("/{id}")
    public R<PlatformProject> get(@PathVariable Long id) {
        return R.ok(platformProjectService.requireById(id));
    }

}