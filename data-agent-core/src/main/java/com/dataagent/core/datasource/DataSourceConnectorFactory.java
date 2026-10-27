package com.dataagent.core.datasource;

import com.dataagent.common.enums.DataSourceType;
import com.dataagent.common.exception.BizException;
import com.dataagent.core.entity.DsDatasource;
import com.dataagent.core.mapper.DsDatasourceMapper;
import com.dataagent.common.util.CredentialEncryptor;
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

    /**
     * 按数据源 ID 创建连接器。
     *
     * @param datasourceId 数据源 ID
     * @return 数据源连接器
     */
    public DataSourceConnector create(Long datasourceId) {
        DsDatasource ds = datasourceMapper.selectById(datasourceId);
        if (ds == null || Boolean.FALSE.equals(ds.getEnabled())) {
            throw new BizException("datasource not found or disabled: " + datasourceId);
        }
        String password = credentialEncryptor.decrypt(ds.getPasswordCipher());
        DataSourceType type = DataSourceType.from(ds.getType());
        return switch (type) {
            case MYSQL -> new JdbcDataSourceConnector(ds.getJdbcUrl(), ds.getUsername(), password, "MYSQL");
            case PGSQL -> new JdbcDataSourceConnector(ds.getJdbcUrl(), ds.getUsername(), password, "PGSQL");
            case DORIS -> new JdbcDataSourceConnector(ds.getJdbcUrl(), ds.getUsername(), password, "DORIS");
        };
    }

    /**
     * 按数据源实体创建连接器。
     *
     * @param ds 数据源配置
     * @return 数据源连接器
     */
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
