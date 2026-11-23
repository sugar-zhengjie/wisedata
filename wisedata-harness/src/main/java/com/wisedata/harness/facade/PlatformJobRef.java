package com.wisedata.harness.facade;

import com.wisedata.common.enums.PlatformJobType;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PlatformJobRef {
    private Long platformJobId;
    private PlatformJobType jobType;
    private String refType;
    private Long refId;
    private String status;
}