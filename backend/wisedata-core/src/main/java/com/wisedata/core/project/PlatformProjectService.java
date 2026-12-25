package com.wisedata.core.project;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.mapper.PlatformProjectMapper;
import com.wisedata.core.model.ProjectModelBootstrapService;
import com.wisedata.core.warehouse.WarehouseTableNaming;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PlatformProjectService {

    private final PlatformProjectMapper projectMapper;
    private final ProjectModelBootstrapService projectModelBootstrapService;

    public List<PlatformProject> listEnabled() {
        return projectMapper.selectList(new LambdaQueryWrapper<PlatformProject>()
                .eq(PlatformProject::getEnabled, true)
                .orderByAsc(PlatformProject::getId));
    }

    public PageResult<PlatformProject> pageEnabled(PageQuery query) {
        return MapperPage.select(projectMapper, new LambdaQueryWrapper<PlatformProject>()
                .eq(PlatformProject::getEnabled, true)
                .orderByAsc(PlatformProject::getId), query);
    }

    public PageResult<PlatformProject> pageAll(PageQuery query) {
        return MapperPage.select(projectMapper, new LambdaQueryWrapper<PlatformProject>()
                .orderByAsc(PlatformProject::getId), query);
    }

    public PlatformProject getById(Long id) {
        return projectMapper.selectById(id);
    }

    public PlatformProject requireById(Long id) {
        PlatformProject p = getById(id);
        if (p == null || Boolean.FALSE.equals(p.getEnabled())) {
            throw new BizException("project not found or disabled: " + id);
        }
        return p;
    }

    public PlatformProject requireByCode(String code) {
        if (!StringUtils.hasText(code)) {
            throw new BizException("project code required");
        }
        PlatformProject p = projectMapper.selectOne(new LambdaQueryWrapper<PlatformProject>()
                .eq(PlatformProject::getCode, code.trim())
                .last("LIMIT 1"));
        if (p == null || Boolean.FALSE.equals(p.getEnabled())) {
            throw new BizException("project not found or disabled: " + code);
        }
        return p;
    }

    public PlatformProject resolveContextProject() {
        long id = ProjectContextHolder.requireProjectId();
        return requireById(id);
    }

    public boolean isEtlAutoApprove(Long projectId) {
        if (projectId == null) {
            return false;
        }
        PlatformProject p = getById(projectId);
        return p != null && Boolean.TRUE.equals(p.getEtlAutoApprove());
    }

    public PlatformProject create(String code, String name, String remark) {
        String normalizedCode = WarehouseTableNaming.normalizeProjectCode(code);
        Long exists = projectMapper.selectCount(new LambdaQueryWrapper<PlatformProject>()
                .eq(PlatformProject::getCode, normalizedCode));
        if (exists != null && exists > 0) {
            throw new BizException("project code already exists: " + normalizedCode);
        }
        PlatformProject p = new PlatformProject();
        p.setCode(normalizedCode);
        p.setName(name);
        p.setRemark(remark);
        p.setEnabled(true);
        p.setCreatedAt(LocalDateTime.now());
        p.setUpdatedAt(LocalDateTime.now());
        projectMapper.insert(p);
        projectModelBootstrapService.bootstrapNewProject(p.getId());
        return p;
    }
}