package com.wisedata.core.semantic.osi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.DerivedDatasetDefinitionKind;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.entity.SemDerivedDataset;
import com.wisedata.core.mapper.SemDerivedDatasetMapper;
import com.wisedata.core.persistence.KeywordFilters;
import com.wisedata.core.persistence.MapperPage;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class DerivedDatasetService {

    private final SemDerivedDatasetMapper derivedDatasetMapper;

    public PageResult<SemDerivedDataset> page(String status, String keyword, PageQuery query) {
        var q = new LambdaQueryWrapper<SemDerivedDataset>()
                .eq(SemDerivedDataset::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(SemDerivedDataset::getId);
        if (status != null && !status.isBlank()) {
            q.eq(SemDerivedDataset::getStatus, status);
        }
        KeywordFilters.applyOrLike(q, keyword, SemDerivedDataset::getCode, SemDerivedDataset::getName);
        return MapperPage.select(derivedDatasetMapper, q, query);
    }

    public SemDerivedDataset getByCode(String code) {
        return derivedDatasetMapper.selectOne(new LambdaQueryWrapper<SemDerivedDataset>()
                .eq(SemDerivedDataset::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemDerivedDataset::getCode, code)
                .last("LIMIT 1"));
    }

    public SemDerivedDataset require(Long id) {
        SemDerivedDataset row = derivedDatasetMapper.selectById(id);
        if (row == null || row.getProjectId() == null || row.getProjectId() != ProjectContextHolder.requireProjectId()) {
            throw new BizException("派生数据集不存在");
        }
        return row;
    }

    @Transactional
    public SemDerivedDataset saveDraft(SemDerivedDataset draft) {
        long projectId = ProjectContextHolder.requireProjectId();
        if (draft.getId() != null) {
            require(draft.getId());
        }
        draft.setProjectId(projectId);
        draft.setStatus(SemanticStatus.DRAFT.name());
        draft.setVersionNo(draft.getVersionNo() != null ? draft.getVersionNo() : 0);
        if (draft.getDefinitionKind() == null || draft.getDefinitionKind().isBlank()) {
            draft.setDefinitionKind(DerivedDatasetDefinitionKind.STRUCTURED_ETL.name());
        }
        if (draft.getOrigin() == null || draft.getOrigin().isBlank()) {
            draft.setOrigin("MANUAL");
        }
        draft.setUpdatedAt(LocalDateTime.now());
        if (draft.getId() == null) {
            draft.setCreatedAt(LocalDateTime.now());
            derivedDatasetMapper.insert(draft);
        } else {
            derivedDatasetMapper.updateById(draft);
        }
        return draft;
    }

    @Transactional
    public SemDerivedDataset publish(Long id) {
        SemDerivedDataset row = require(id);
        row.setStatus(SemanticStatus.PUBLISHED.name());
        row.setUpdatedAt(LocalDateTime.now());
        derivedDatasetMapper.updateById(row);
        return row;
    }

    @Transactional
    public void delete(Long id) {
        require(id);
        derivedDatasetMapper.deleteById(id);
    }
}