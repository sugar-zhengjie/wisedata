package com.wisedata.core.analytics;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectAuthContext;
import com.wisedata.common.context.ProjectAuthContextHolder;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.context.UserContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.BiRowPolicy;
import com.wisedata.core.mapper.BiRowPolicyMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RowPolicyService {

    private static final Set<String> OPS = Set.of("eq", "ne", "gt", "gte", "lt", "lte", "like", "in");

    private final BiRowPolicyMapper policyMapper;
    private final DatasetService datasetService;

    public List<BiRowPolicy> list(Long datasetId) {
        LambdaQueryWrapper<BiRowPolicy> query = new LambdaQueryWrapper<BiRowPolicy>()
                .eq(BiRowPolicy::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(BiRowPolicy::getId);
        if (datasetId != null) {
            query.eq(BiRowPolicy::getDatasetId, datasetId);
        }
        return policyMapper.selectList(query);
    }

    public PageResult<BiRowPolicy> page(Long datasetId, PageQuery pageQuery) {
        LambdaQueryWrapper<BiRowPolicy> query = new LambdaQueryWrapper<BiRowPolicy>()
                .eq(BiRowPolicy::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(BiRowPolicy::getId);
        if (datasetId != null) {
            query.eq(BiRowPolicy::getDatasetId, datasetId);
        }
        return MapperPage.select(policyMapper, query, pageQuery);
    }

    public BiRowPolicy save(BiRowPolicy policy) {
        if (policy.getDatasetId() == null || policy.getColumnName() == null || policy.getRoleCode() == null) {
            throw new BizException("dataset, role and column are required");
        }
        String op = policy.getOp() == null ? "eq" : policy.getOp().trim().toLowerCase(Locale.ROOT);
        if (!OPS.contains(op)) {
            throw new BizException("unsupported filter op");
        }
        boolean columnExists = datasetService.listColumns(policy.getDatasetId()).stream()
                .anyMatch(column -> policy.getColumnName().equals(column.getColumnName()));
        if (!columnExists) {
            throw new BizException("字段不存在: " + policy.getColumnName());
        }
        policy.setOp(op);
        policy.setRoleCode(policy.getRoleCode().trim().toUpperCase(Locale.ROOT));
        policy.setProjectId(ProjectContextHolder.requireProjectId());
        if (policy.getId() == null) {
            policy.setCreatedAt(LocalDateTime.now());
            policyMapper.insert(policy);
        } else {
            policyMapper.updateById(policy);
        }
        return policy;
    }

    public void delete(Long id) {
        BiRowPolicy policy = policyMapper.selectById(id);
        if (policy == null || !Long.valueOf(ProjectContextHolder.requireProjectId()).equals(policy.getProjectId())) {
            throw new BizException("policy not found");
        }
        policyMapper.deleteById(id);
    }

    public boolean hasPolicies(Long datasetId) {
        if (datasetId == null) {
            return false;
        }
        Long count = policyMapper.selectCount(new LambdaQueryWrapper<BiRowPolicy>()
                .eq(BiRowPolicy::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(BiRowPolicy::getDatasetId, datasetId));
        return count != null && count > 0;
    }

    public List<AnalyticsFilter> filtersFor(Long datasetId, boolean enforce) {
        if (!enforce || datasetId == null || UserContextHolder.isPlatformAdmin()) {
            return List.of();
        }
        ProjectAuthContext auth = ProjectAuthContextHolder.get();
        if (auth == null || auth.roleCode() == null || auth.roleCode().isBlank()) {
            return List.of();
        }
        List<BiRowPolicy> policies = policyMapper.selectList(new LambdaQueryWrapper<BiRowPolicy>()
                .eq(BiRowPolicy::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(BiRowPolicy::getDatasetId, datasetId)
                .eq(BiRowPolicy::getRoleCode, auth.roleCode()));
        List<AnalyticsFilter> filters = new ArrayList<>();
        for (BiRowPolicy policy : policies) {
            AnalyticsFilter filter = new AnalyticsFilter();
            filter.setColumn(policy.getColumnName());
            filter.setOp(policy.getOp());
            filter.setValue(policy.getValueText());
            filters.add(filter);
        }
        return filters;
    }
}
