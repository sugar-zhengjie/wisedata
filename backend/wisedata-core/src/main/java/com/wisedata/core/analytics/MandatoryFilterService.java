package com.wisedata.core.analytics;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.BiMandatoryFilter;
import com.wisedata.core.mapper.BiMandatoryFilterMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class MandatoryFilterService {

    private static final Set<String> OPS = Set.of("eq", "ne", "gt", "gte", "lt", "lte", "like", "in");

    private final BiMandatoryFilterMapper mapper;
    private final DatasetService datasetService;

    public List<BiMandatoryFilter> list(Long datasetId) {
        LambdaQueryWrapper<BiMandatoryFilter> query = new LambdaQueryWrapper<BiMandatoryFilter>()
                .eq(BiMandatoryFilter::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(BiMandatoryFilter::getId);
        if (datasetId != null) {
            query.and(w -> w.isNull(BiMandatoryFilter::getDatasetId).or().eq(BiMandatoryFilter::getDatasetId, datasetId));
        }
        return mapper.selectList(query);
    }

    public PageResult<BiMandatoryFilter> page(Long datasetId, PageQuery pageQuery) {
        LambdaQueryWrapper<BiMandatoryFilter> query = new LambdaQueryWrapper<BiMandatoryFilter>()
                .eq(BiMandatoryFilter::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(BiMandatoryFilter::getId);
        if (datasetId != null) {
            query.and(w -> w.isNull(BiMandatoryFilter::getDatasetId).or().eq(BiMandatoryFilter::getDatasetId, datasetId));
        }
        return MapperPage.select(mapper, query, pageQuery);
    }

    public BiMandatoryFilter save(BiMandatoryFilter row) {
        if (row.getColumnName() == null) {
            throw new BizException("column is required");
        }
        String op = row.getOp() == null ? "eq" : row.getOp().trim().toLowerCase(Locale.ROOT);
        if (!OPS.contains(op)) {
            throw new BizException("unsupported filter op");
        }
        if (row.getDatasetId() != null) {
            boolean columnExists = datasetService.listColumns(row.getDatasetId()).stream()
                    .anyMatch(c -> row.getColumnName().equals(c.getColumnName()));
            if (!columnExists) {
                throw new BizException("字段不存在: " + row.getColumnName());
            }
        }
        row.setOp(op);
        row.setProjectId(ProjectContextHolder.requireProjectId());
        row.setEnabled(row.getEnabled() == null || row.getEnabled());
        if (row.getId() == null) {
            row.setCreatedAt(LocalDateTime.now());
            mapper.insert(row);
        } else {
            mapper.updateById(row);
        }
        return row;
    }

    public void delete(Long id) {
        BiMandatoryFilter row = mapper.selectById(id);
        if (row == null || !Long.valueOf(ProjectContextHolder.requireProjectId()).equals(row.getProjectId())) {
            throw new BizException("mandatory filter not found");
        }
        mapper.deleteById(id);
    }

    public List<AnalyticsFilter> filtersFor(Long datasetId) {
        List<BiMandatoryFilter> rows = mapper.selectList(new LambdaQueryWrapper<BiMandatoryFilter>()
                .eq(BiMandatoryFilter::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(BiMandatoryFilter::getEnabled, true)
                .and(w -> w.isNull(BiMandatoryFilter::getDatasetId)
                        .or(datasetId != null, inner -> inner.eq(BiMandatoryFilter::getDatasetId, datasetId))));
        List<AnalyticsFilter> filters = new ArrayList<>();
        for (BiMandatoryFilter row : rows) {
            AnalyticsFilter filter = new AnalyticsFilter();
            filter.setColumn(row.getColumnName());
            filter.setOp(row.getOp());
            filter.setValue(row.getValueText());
            filters.add(filter);
        }
        return filters;
    }
}