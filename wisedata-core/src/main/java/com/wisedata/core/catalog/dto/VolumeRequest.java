package com.wisedata.core.catalog.dto;

import lombok.Data;

@Data
public class VolumeRequest {
    private Long id;
    private String code;
    private String name;
    private String volumeType;
    private String storageUri;
    private String remark;
}