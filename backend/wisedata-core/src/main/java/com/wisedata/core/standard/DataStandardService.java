package com.wisedata.core.standard;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.entity.StdCodeSet;
import com.wisedata.core.entity.StdCodeValue;
import com.wisedata.core.entity.StdField;
import com.wisedata.core.entity.StdUnit;
import com.wisedata.core.mapper.StdCodeSetMapper;
import com.wisedata.core.mapper.StdCodeValueMapper;
import com.wisedata.core.mapper.StdFieldMapper;
import com.wisedata.core.mapper.StdUnitMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DataStandardService {

    private final StdUnitMapper unitMapper;
    private final StdCodeSetMapper codeSetMapper;
    private final StdCodeValueMapper codeValueMapper;
    private final StdFieldMapper fieldMapper;

    public List<StdUnit> listUnits() {
        return unitMapper.selectList(new LambdaQueryWrapper<StdUnit>()
                .eq(StdUnit::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByAsc(StdUnit::getCode));
    }

    public PageResult<StdUnit> pageUnits(PageQuery query, String keyword) {
        LambdaQueryWrapper<StdUnit> wrapper = new LambdaQueryWrapper<StdUnit>()
                .eq(StdUnit::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByAsc(StdUnit::getCode);
        com.wisedata.core.persistence.KeywordFilters.applyOrLike(
                wrapper, keyword, StdUnit::getCode, StdUnit::getName, StdUnit::getSymbol);
        return MapperPage.select(unitMapper, wrapper, query);
    }

    public StdUnit saveUnit(StdUnit row) {
        row.setProjectId(ProjectContextHolder.requireProjectId());
        if (row.getScaleFactor() == null) {
            row.setScaleFactor(1d);
        }
        if (row.getId() == null) {
            unitMapper.insert(row);
        } else {
            unitMapper.updateById(row);
        }
        return row;
    }

    public List<StdCodeSet> listCodeSets() {
        return codeSetMapper.selectList(new LambdaQueryWrapper<StdCodeSet>()
                .eq(StdCodeSet::getProjectId, ProjectContextHolder.requireProjectId()));
    }

    public PageResult<StdCodeSet> pageCodeSets(PageQuery query, String keyword) {
        LambdaQueryWrapper<StdCodeSet> wrapper = new LambdaQueryWrapper<StdCodeSet>()
                .eq(StdCodeSet::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByAsc(StdCodeSet::getId);
        com.wisedata.core.persistence.KeywordFilters.applyOrLike(wrapper, keyword, StdCodeSet::getCode, StdCodeSet::getName);
        return MapperPage.select(codeSetMapper, wrapper, query);
    }

    public StdCodeSet saveCodeSet(StdCodeSet row) {
        row.setProjectId(ProjectContextHolder.requireProjectId());
        if (row.getId() == null) {
            codeSetMapper.insert(row);
        } else {
            codeSetMapper.updateById(row);
        }
        return row;
    }

    public List<StdCodeValue> listCodeValues(Long setId) {
        return codeValueMapper.selectList(new LambdaQueryWrapper<StdCodeValue>()
                .eq(StdCodeValue::getSetId, setId)
                .orderByAsc(StdCodeValue::getSortOrder));
    }

    public PageResult<StdCodeValue> pageCodeValues(Long setId, PageQuery query) {
        return MapperPage.select(codeValueMapper, new LambdaQueryWrapper<StdCodeValue>()
                .eq(StdCodeValue::getSetId, setId)
                .orderByAsc(StdCodeValue::getSortOrder), query);
    }

    public StdCodeValue saveCodeValue(StdCodeValue row) {
        if (row.getSetId() == null) {
            throw new BizException("setId required");
        }
        if (row.getEnabled() == null) {
            row.setEnabled(true);
        }
        if (row.getId() == null) {
            codeValueMapper.insert(row);
        } else {
            codeValueMapper.updateById(row);
        }
        return row;
    }

    public void deleteCodeValue(Long id) {
        codeValueMapper.deleteById(id);
    }

    public List<StdField> listFields() {
        return fieldMapper.selectList(new LambdaQueryWrapper<StdField>()
                .eq(StdField::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByAsc(StdField::getCode));
    }

    public PageResult<StdField> pageFields(PageQuery query, String keyword) {
        LambdaQueryWrapper<StdField> wrapper = new LambdaQueryWrapper<StdField>()
                .eq(StdField::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByAsc(StdField::getCode);
        com.wisedata.core.persistence.KeywordFilters.applyOrLike(wrapper, keyword, StdField::getCode, StdField::getName);
        return MapperPage.select(fieldMapper, wrapper, query);
    }

    public StdField saveField(StdField row) {
        row.setProjectId(ProjectContextHolder.requireProjectId());
        if (row.getId() == null) {
            fieldMapper.insert(row);
        } else {
            fieldMapper.updateById(row);
        }
        return row;
    }

    public void deleteField(Long id) {
        fieldMapper.deleteById(id);
    }
}