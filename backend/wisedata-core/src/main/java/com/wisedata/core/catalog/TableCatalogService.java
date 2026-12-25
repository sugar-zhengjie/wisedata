package com.wisedata.core.catalog;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.entity.CatTableAsset;
import com.wisedata.core.mapper.CatTableAssetMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class TableCatalogService {

    private final CatTableAssetMapper tableAssetMapper;

    public List<CatTableAsset> list() {
        return tableAssetMapper.selectList(new LambdaQueryWrapper<CatTableAsset>()
                .eq(CatTableAsset::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(CatTableAsset::getId));
    }

    public PageResult<CatTableAsset> page(PageQuery query) {
        return MapperPage.select(tableAssetMapper, new LambdaQueryWrapper<CatTableAsset>()
                .eq(CatTableAsset::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(CatTableAsset::getId), query);
    }

    public CatTableAsset save(CatTableAsset asset) {
        asset.setProjectId(ProjectContextHolder.requireProjectId());
        asset.setUpdatedAt(LocalDateTime.now());
        if (asset.getId() == null) {
            asset.setCreatedAt(LocalDateTime.now());
            tableAssetMapper.insert(asset);
        } else {
            tableAssetMapper.updateById(asset);
        }
        return asset;
    }
}