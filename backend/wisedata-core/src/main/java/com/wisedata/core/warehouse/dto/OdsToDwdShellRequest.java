package com.wisedata.core.warehouse.dto;

import lombok.Data;

@Data
public class OdsToDwdShellRequest {
    private Long odsDatasetId;
    /** 默认 {odsCode}_dwd */
    private String dwdCode;
    private Long domainId;
}