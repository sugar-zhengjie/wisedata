package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 语义自动发现：ODS 仅建议维度候选，指标草案在 DWD 及以上生成。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "wisedata.semantic")
public class SemanticProperties {

    /** ODS 导入后是否自动跑语义发现（维度/实体） */
    private boolean odsAutoDiscover = true;

    /** ODS 上是否为数值列生成指标草案（默认否，与发布门禁一致） */
    private boolean odsAutoDiscoverMetrics = false;

    /** 从该层起才自动生成指标草案（DWD,DWS,ADS,DIM） */
    private String discoverMetricsFromLayer = "DWD";

    private boolean derivedDatasetEnabled = true;
    private boolean etlAutoExtract = true;
    private boolean askV2CatalogMaintain = true;
    /** TABLE = read materialized table; DEFINED = expand model SQL */
    private String queryDefaultMaterialization = "TABLE";
    private double verifyFloatEpsilon = 1.0e-9;
}