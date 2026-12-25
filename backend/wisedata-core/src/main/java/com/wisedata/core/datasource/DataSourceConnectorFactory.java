package com.wisedata.core.datasource;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.DataSourceType;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.util.CredentialEncryptor;
import com.wisedata.core.entity.DsDatasource;
import com.wisedata.core.mapper.DsDatasourceMapper;
import com.wisedata.core.project.ProjectResourceGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 数据源连接器工厂，根据配置创建 JDBC 连接器。
 */
@Component
@RequiredArgsConstructor
public class DataSourceConnectorFactory {

    private final DsDatasourceMapper datasourceMapper;
    private final CredentialEncryptor credentialEncryptor;

    public DataSourceConnector create(Long datasourceId) {
        DsDatasource ds = datasourceMapper.selectById(datasourceId);
        if (ds == null || Boolean.FALSE.equals(ds.getEnabled())) {
            throw new BizException("datasource not found or disabled: " + datasourceId);
        }
        if (ProjectContextHolder.get() != null) {
            ProjectResourceGuard.assertSameProject(ds.getProjectId(), "数据源");
        }
        return create(ds);
    }

    public DataSourceConnector create(DsDatasource ds) {
        String password = credentialEncryptor.decrypt(ds.getPasswordCipher());
        DataSourceType type = DataSourceType.from(ds.getType());
        return switch (type) {
            case MYSQL -> new JdbcDataSourceConnector(ds.getJdbcUrl(), ds.getUsername(), password, "MYSQL");
            case PGSQL -> new JdbcDataSourceConnector(ds.getJdbcUrl(), ds.getUsername(), password, "PGSQL");
            case DORIS -> new JdbcDataSourceConnector(ds.getJdbcUrl(), ds.getUsername(), password, "DORIS");
        };
    }
}