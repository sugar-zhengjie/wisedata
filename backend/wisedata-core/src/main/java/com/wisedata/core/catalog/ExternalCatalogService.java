package com.wisedata.core.catalog;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.entity.CatExternalMirror;
import com.wisedata.core.mapper.CatExternalMirrorMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ExternalCatalogService {

    private final CatExternalMirrorMapper mapper;

    public List<CatExternalMirror> list() {
        return mapper.selectList(new LambdaQueryWrapper<CatExternalMirror>()
                .eq(CatExternalMirror::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(CatExternalMirror::getId));
    }

    public PageResult<CatExternalMirror> page(PageQuery query) {
        return MapperPage.select(mapper, new LambdaQueryWrapper<CatExternalMirror>()
                .eq(CatExternalMirror::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(CatExternalMirror::getId), query);
    }

    public CatExternalMirror save(CatExternalMirror mirror) {
        mirror.setProjectId(ProjectContextHolder.requireProjectId());
        if (mirror.getId() == null) {
            mirror.setCreatedAt(LocalDateTime.now());
            mapper.insert(mirror);
        } else {
            mapper.updateById(mirror);
        }
        return mirror;
    }

    public int syncPlaceholder(Long mirrorId) {
        return 0;
    }
}