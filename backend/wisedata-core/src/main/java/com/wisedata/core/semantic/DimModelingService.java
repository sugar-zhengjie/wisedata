package com.wisedata.core.semantic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.entity.SemFact;
import com.wisedata.core.entity.SemFactDimRel;
import com.wisedata.core.mapper.SemFactDimRelMapper;
import com.wisedata.core.mapper.SemFactMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class DimModelingService {

    private final SemFactMapper factMapper;
    private final SemFactDimRelMapper relMapper;
    private final DatasetService datasetService;
    private final SemanticDiscoveryService discoveryService;
    private final ObjectMapper objectMapper;

    public List<SemFact> listFacts() {
        return factMapper.selectList(new LambdaQueryWrapper<SemFact>()
                .eq(SemFact::getProjectId, ProjectContextHolder.requireProjectId()));
    }

    public PageResult<SemFact> pageFacts(PageQuery query) {
        return MapperPage.select(factMapper, new LambdaQueryWrapper<SemFact>()
                .eq(SemFact::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(SemFact::getId), query);
    }

    public SemFact saveFact(SemFact fact) {
        fact.setProjectId(ProjectContextHolder.requireProjectId());
        if (fact.getId() == null) {
            fact.setCreatedAt(LocalDateTime.now());
            factMapper.insert(fact);
        } else {
            factMapper.updateById(fact);
        }
        return fact;
    }

    public List<SemFactDimRel> listRelations(Long factId) {
        return relMapper.selectList(new LambdaQueryWrapper<SemFactDimRel>().eq(SemFactDimRel::getFactId, factId));
    }

    public SemFactDimRel saveRelation(SemFactDimRel rel) {
        if (rel.getFactId() == null || rel.getDimDatasetId() == null) {
            throw new BizException("factId and dimDatasetId required");
        }
        if (rel.getId() == null) {
            relMapper.insert(rel);
        } else {
            relMapper.updateById(rel);
        }
        return rel;
    }

    @Transactional
    public Map<String, Object> reverseDraftFromDwd(Long datasetId, String triggeredBy) {
        DsDataset dataset = datasetService.getById(datasetId);
        if (dataset == null || dataset.getLayer() == null
                || !"DWD".equalsIgnoreCase(dataset.getLayer())) {
            throw new BizException("仅支持 layer=DWD 的数据集");
        }
        var discoverRun = discoveryService.discoverFromDataset(datasetId, triggeredBy);
        SemFact fact = factMapper.selectOne(new LambdaQueryWrapper<SemFact>()
                .eq(SemFact::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemFact::getFactDatasetId, datasetId)
                .last("LIMIT 1"));
        if (fact == null) {
            fact = new SemFact();
            fact.setProjectId(ProjectContextHolder.requireProjectId());
            fact.setFactDatasetId(datasetId);
            fact.setGrainDescription("DWD 逆向草案");
            fact.setCreatedAt(LocalDateTime.now());
            factMapper.insert(fact);
        }
        List<DsDatasetColumn> columns = datasetService.listColumns(datasetId);
        int rels = 0;
        for (DsDatasetColumn col : columns) {
            String name = col.getColumnName().toLowerCase(Locale.ROOT);
            if (!name.endsWith("_id") || name.length() <= 3) {
                continue;
            }
            String dimCode = name.substring(0, name.length() - 3);
            Long dimDatasetId = datasetIdFromCode(dimCode);
            if (dimDatasetId == null) {
                continue;
            }
            Map<String, String> keys = new LinkedHashMap<>();
            keys.put("factKey", col.getColumnName());
            keys.put("dimKey", "id");
            SemFactDimRel rel = new SemFactDimRel();
            rel.setFactId(fact.getId());
            rel.setDimDatasetId(dimDatasetId);
            try {
                rel.setJoinKeysJson(objectMapper.writeValueAsString(keys));
            } catch (Exception ex) {
                rel.setJoinKeysJson("{\"factKey\":\"" + col.getColumnName() + "\",\"dimKey\":\"id\"}");
            }
            rel.setRoleName(dimCode);
            relMapper.insert(rel);
            rels++;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("discoverRun", discoverRun);
        result.put("factId", fact.getId());
        result.put("relationsCreated", rels);
        return result;
    }

    private Long datasetIdFromCode(String code) {
        List<DsDataset> list = datasetService.listWarehouseSemantic();
        for (DsDataset d : list) {
            if ("DIM".equalsIgnoreCase(d.getLayer()) && code.equalsIgnoreCase(d.getCode())) {
                return d.getId();
            }
        }
        return null;
    }
}