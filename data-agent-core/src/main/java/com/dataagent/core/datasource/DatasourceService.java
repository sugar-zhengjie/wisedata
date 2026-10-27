package com.dataagent.core.datasource;

import com.dataagent.common.exception.BizException;
import com.dataagent.common.util.CredentialEncryptor;
import com.dataagent.core.datasource.dto.DatasourceRequest;
import com.dataagent.core.entity.DsDatasource;
import com.dataagent.core.entity.DsDataset;
import com.dataagent.core.mapper.DsDatasetMapper;
import com.dataagent.core.mapper.DsDatasourceMapper;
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

    /**
     * 查询全部数据源。
     *
     * @return 数据源列表，按 ID 降序
     */
    public List<DsDatasource> list() {
        return datasourceMapper.selectList(new LambdaQueryWrapper<DsDatasource>().orderByDesc(DsDatasource::getId));
    }

    /**
     * 按 ID 获取数据源，不存在则抛异常。
     *
     * @param id 数据源 ID
     * @return 数据源实体
     */
    public DsDatasource getById(Long id) {
        DsDatasource ds = datasourceMapper.selectById(id);
        if (ds == null) {
            throw new BizException("datasource not found");
        }
        return ds;
    }

    /**
     * 保存或更新数据源配置。
     *
     * @param request 数据源请求
     * @return 保存后的实体
     */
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

    /**
     * 删除数据源，被数据集引用时不允许删除。
     *
     * @param id 数据源 ID
     */
    public void delete(Long id) {
        Long refCount = datasetMapper.selectCount(new LambdaQueryWrapper<DsDataset>()
                .eq(DsDataset::getDatasourceId, id));
        if (refCount != null && refCount > 0) {
            throw new BizException("datasource is referenced by datasets");
        }
        datasourceMapper.deleteById(id);
    }

    /**
     * 测试已保存数据源的连接。
     *
     * @param id 数据源 ID
     * @return 连接成功返回 true
     */
    public boolean testConnection(Long id) {
        return connectorFactory.create(id).testConnection();
    }

    /**
     * 使用请求参数测试连接（新建或未改密码时使用已有密文）。
     *
     * @param request 数据源请求
     * @return 连接成功返回 true
     */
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

    /**
     * 列出数据源下的表名。
     *
     * @param id     数据源 ID
     * @param schema schema 名称，可为 null
     * @return 表名列表
     */
    public List<String> listTables(Long id, String schema) {
        return connectorFactory.create(id).listTables(schema);
    }
}
