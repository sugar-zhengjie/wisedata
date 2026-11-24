package com.wisedata.core.catalog;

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
        return mapper.selectList(new LambdaQueryWrapper<CatModelAsset>().orderByDesc(CatModelAsset::getId));
    }

    public CatModelAsset save(CatModelAsset asset) {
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