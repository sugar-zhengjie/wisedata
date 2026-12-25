package com.wisedata.core.warehouse.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class OdsToDwdShellResult {
    private Long odsDatasetId;
    private String odsCode;
    private Long dwdDatasetId;
    private String dwdCode;
    private boolean created;
    private String message;
}