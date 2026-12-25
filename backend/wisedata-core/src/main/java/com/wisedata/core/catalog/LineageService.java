package com.wisedata.core.catalog;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.entity.CatLineageEdge;
import com.wisedata.core.mapper.CatLineageEdgeMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class LineageService {

    private final CatLineageEdgeMapper mapper;

    public List<CatLineageEdge> list() {
        return mapper.selectList(new LambdaQueryWrapper<CatLineageEdge>()
                .eq(CatLineageEdge::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(CatLineageEdge::getId));
    }

    public PageResult<CatLineageEdge> page(PageQuery query) {
        return MapperPage.select(mapper, new LambdaQueryWrapper<CatLineageEdge>()
                .eq(CatLineageEdge::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(CatLineageEdge::getId), query);
    }

    public CatLineageEdge addEdge(String fromRef, String toRef, String edgeType) {
        CatLineageEdge edge = new CatLineageEdge();
        edge.setProjectId(ProjectContextHolder.requireProjectId());
        edge.setFromRef(fromRef);
        edge.setToRef(toRef);
        edge.setEdgeType(edgeType);
        edge.setCreatedAt(LocalDateTime.now());
        mapper.insert(edge);
        return edge;
    }
}