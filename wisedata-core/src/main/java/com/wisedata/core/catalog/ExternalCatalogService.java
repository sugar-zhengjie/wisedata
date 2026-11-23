package com.wisedata.core.catalog;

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
        return mapper.selectList(new LambdaQueryWrapper<CatExternalMirror>().orderByDesc(CatExternalMirror::getId));
    }

    public CatExternalMirror save(CatExternalMirror mirror) {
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