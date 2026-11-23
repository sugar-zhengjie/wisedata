package com.wisedata.core.catalog;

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
        return tableAssetMapper.selectList(new LambdaQueryWrapper<CatTableAsset>().orderByDesc(CatTableAsset::getId));
    }

    public CatTableAsset save(CatTableAsset asset) {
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