package com.wisedata.core.warehouse;

import com.wisedata.common.exception.BizException;
import com.wisedata.common.util.SqlIdentifierValidator;
import com.wisedata.core.config.WarehouseProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

@Service
@RequiredArgsConstructor
@Slf4j
public class WarehouseSchemaAlterService {

    private final WarehouseProperties warehouseProperties;

    public void ensureColumn(String tableName, String columnName, String sqlType) {
        if (!warehouseProperties.isAllowDdlAlter()) {
            return;
        }
        if (!StringUtils.hasText(tableName) || !StringUtils.hasText(columnName)) {
            return;
        }
        SqlIdentifierValidator.validateTableName(tableName);
        SqlIdentifierValidator.validateColumnName(columnName);
        String dialect = warehouseProperties.getDialect() != null ? warehouseProperties.getDialect().toUpperCase() : "MYSQL";
        if (!"MYSQL".equals(dialect)) {
            throw new BizException("warehouse DDL alter only supported for MYSQL in this release");
        }
        String type = StringUtils.hasText(sqlType) ? sqlType : "VARCHAR(512)";
        String sql = "ALTER TABLE " + tableName + " ADD COLUMN " + columnName + " " + type + " NULL";
        try (Connection c = DriverManager.getConnection(
                warehouseProperties.getUrl(), warehouseProperties.getUsername(), warehouseProperties.getPassword());
             Statement st = c.createStatement()) {
            st.execute(sql);
            log.info("Added warehouse column {}.{}", tableName, columnName);
        } catch (Exception e) {
            if (e.getMessage() != null && e.getMessage().toLowerCase().contains("duplicate column")) {
                return;
            }
            throw new BizException("warehouse ADD COLUMN failed: " + e.getMessage());
        }
    }
}