package com.wisedata.core.datasource;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.MemoryPages;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.common.util.CredentialEncryptor;
import com.wisedata.core.datasource.dto.DatasourceRequest;
import com.wisedata.core.entity.DsDatasource;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.mapper.DsDatasetMapper;
import com.wisedata.core.mapper.DsDatasourceMapper;
import com.wisedata.core.project.ProjectResourceGuard;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 数据源配置管理服务。
 */
@Service
@RequiredArgsConstructor
public class DatasourceService {

    private final DsDatasourceMapper datasourceMapper;
    private final DsDatasetMapper datasetMapper;
    private final DataSourceConnectorFactory connectorFactory;
    private final CredentialEncryptor credentialEncryptor;

    public List<DsDatasource> list() {
        return datasourceMapper.selectList(new LambdaQueryWrapper<DsDatasource>()
                .eq(DsDatasource::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(DsDatasource::getId));
    }

    public PageResult<DsDatasource> page(PageQuery query, String keyword) {
        LambdaQueryWrapper<DsDatasource> wrapper = new LambdaQueryWrapper<DsDatasource>()
                .eq(DsDatasource::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(DsDatasource::getId);
        com.wisedata.core.persistence.KeywordFilters.applyOrLike(
                wrapper, keyword, DsDatasource::getName, DsDatasource::getType);
        return MapperPage.select(datasourceMapper, wrapper, query);
    }

    public DsDatasource getById(Long id) {
        DsDatasource ds = datasourceMapper.selectById(id);
        if (ds == null) {
            throw new BizException("datasource not found");
        }
        ProjectResourceGuard.assertSameProject(ds.getProjectId(), "数据源");
        return ds;
    }

    @Transactional
    public DsDatasource save(DatasourceRequest request) {
        DsDatasource entity = new DsDatasource();
        entity.setId(request.getId());
        entity.setName(request.getName());
        entity.setType(request.getType());
        entity.setJdbcUrl(request.getJdbcUrl());
        entity.setUsername(request.getUsername());
        entity.setRemark(request.getRemark());
        entity.setEnabled(request.getEnabled());
        entity.setUpdatedAt(LocalDateTime.now());
        entity.setProjectId(ProjectContextHolder.requireProjectId());
        if (request.getPassword() != null && !request.getPassword().isBlank()) {
            entity.setPasswordCipher(credentialEncryptor.encrypt(request.getPassword()));
        }
        if (entity.getId() == null) {
            if (request.getPassword() == null || request.getPassword().isBlank()) {
                throw new BizException("password required for new datasource");
            }
            entity.setCreatedAt(LocalDateTime.now());
            datasourceMapper.insert(entity);
        } else {
            DsDatasource existing = getById(entity.getId());
            if (request.getPassword() == null || request.getPassword().isBlank()) {
                entity.setPasswordCipher(existing.getPasswordCipher());
            }
            datasourceMapper.updateById(entity);
        }
        return entity;
    }

    public void delete(Long id) {
        getById(id);
        Long refCount = datasetMapper.selectCount(new LambdaQueryWrapper<DsDataset>()
                .eq(DsDataset::getDatasourceId, id)
                .eq(DsDataset::getProjectId, ProjectContextHolder.requireProjectId()));
        if (refCount != null && refCount > 0) {
            throw new BizException("datasource is referenced by datasets");
        }
        datasourceMapper.deleteById(id);
    }

    public boolean testConnection(Long id) {
        return connectorFactory.create(id).testConnection();
    }

    public boolean testConnection(DatasourceRequest request) {
        DsDatasource temp = new DsDatasource();
        temp.setType(request.getType());
        temp.setJdbcUrl(request.getJdbcUrl());
        temp.setUsername(request.getUsername());
        temp.setPasswordCipher(credentialEncryptor.encrypt(
                request.getPassword() != null ? request.getPassword() : ""));
        temp.setEnabled(true);
        if (request.getPassword() == null || request.getPassword().isBlank()) {
            if (request.getId() != null) {
                temp.setPasswordCipher(getById(request.getId()).getPasswordCipher());
            } else {
                throw new BizException("password required");
            }
        }
        return connectorFactory.create(temp).testConnection();
    }

    public List<String> listTables(Long id, String schema) {
        return connectorFactory.create(id).listTables(schema);
    }

    public PageResult<String> pageTables(Long id, String schema, PageQuery query) {
        return MemoryPages.slice(listTables(id, schema), query);
    }
}