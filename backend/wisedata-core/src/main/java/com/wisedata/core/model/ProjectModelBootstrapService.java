package com.wisedata.core.model;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.entity.AiModelConfig;
import com.wisedata.core.mapper.AiModelConfigMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 新项目从默认项目（id=1）复制模型基础配置。
 */
@Service
@RequiredArgsConstructor
public class ProjectModelBootstrapService {

    private final AiModelConfigMapper modelConfigMapper;

    public boolean hasAnyConfig(long projectId) {
        Long count = modelConfigMapper.selectCount(new LambdaQueryWrapper<AiModelConfig>()
                .eq(AiModelConfig::getProjectId, projectId));
        return count != null && count > 0;
    }

    @Transactional
    public int bootstrapFromDefaultProject(long targetProjectId) {
        if (targetProjectId == ProjectContextHolder.DEFAULT_PROJECT_ID) {
            throw new BizException("默认项目无需引导");
        }
        if (hasAnyConfig(targetProjectId)) {
            throw new BizException("当前项目已有模型配置，请勿重复引导");
        }
        return copyFrom(ProjectContextHolder.DEFAULT_PROJECT_ID, targetProjectId);
    }

    /**
     * 新建项目时自动调用。
     */
    @Transactional
    public void bootstrapNewProject(long targetProjectId) {
        if (targetProjectId == ProjectContextHolder.DEFAULT_PROJECT_ID) {
            return;
        }
        if (hasAnyConfig(targetProjectId)) {
            return;
        }
        copyFrom(ProjectContextHolder.DEFAULT_PROJECT_ID, targetProjectId);
    }

    private int copyFrom(long sourceProjectId, long targetProjectId) {
        List<AiModelConfig> source = modelConfigMapper.selectList(new LambdaQueryWrapper<AiModelConfig>()
                .eq(AiModelConfig::getProjectId, sourceProjectId)
                .orderByAsc(AiModelConfig::getId));
        if (source.isEmpty()) {
            return 0;
        }
        int n = 0;
        LocalDateTime now = LocalDateTime.now();
        for (AiModelConfig s : source) {
            AiModelConfig t = new AiModelConfig();
            t.setProjectId(targetProjectId);
            t.setName(s.getName());
            t.setModelType(s.getModelType());
            t.setProvider(s.getProvider());
            t.setBaseUrl(s.getBaseUrl());
            t.setApiKeyCipher(s.getApiKeyCipher());
            t.setModelName(s.getModelName());
            t.setExtraParams(s.getExtraParams());
            t.setIsDefault(s.getIsDefault());
            t.setEnabled(s.getEnabled());
            t.setCreatedAt(now);
            t.setUpdatedAt(now);
            modelConfigMapper.insert(t);
            n++;
        }
        return n;
    }
}