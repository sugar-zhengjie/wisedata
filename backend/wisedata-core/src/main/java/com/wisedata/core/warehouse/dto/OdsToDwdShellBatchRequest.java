package com.wisedata.core.warehouse.dto;

import lombok.Data;

@Data
public class OdsToDwdShellBatchRequest {
    /** 演示/临床包默认域 */
    private String ensureDomainCode = "clinical";
    private String ensureDomainName = "临床试验";
    /** 将确保后的数据域写回尚无 domain 的 ODS */
    private boolean backfillOdsDomain = true;
}