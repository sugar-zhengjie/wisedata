package com.wisedata.core.catalog;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.entity.CatModelAsset;
import com.wisedata.core.mapper.CatModelAssetMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ModelCatalogService {

    private final CatModelAssetMapper mapper;

    public List<CatModelAsset> list() {
        return mapper.selectList(new LambdaQueryWrapper<CatModelAsset>()
                .eq(CatModelAsset::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(CatModelAsset::getId));
    }

    public PageResult<CatModelAsset> page(PageQuery query) {
        return MapperPage.select(mapper, new LambdaQueryWrapper<CatModelAsset>()
                .eq(CatModelAsset::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(CatModelAsset::getId), query);
    }

    public CatModelAsset save(CatModelAsset asset) {
        asset.setProjectId(ProjectContextHolder.requireProjectId());
        if (asset.getId() == null) {
            asset.setCreatedAt(LocalDateTime.now());
            mapper.insert(asset);
        } else {
            mapper.updateById(asset);
        }
        return asset;
    }

    /** Placeholder sync for future ML registry integration. */
    public int syncPlaceholder() {
        return 0;
    }
}