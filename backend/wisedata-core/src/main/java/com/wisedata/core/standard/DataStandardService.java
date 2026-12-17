package com.wisedata.core.standard;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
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