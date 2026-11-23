package com.wisedata.etl.flow.dto;

import com.wisedata.core.entity.EtlJobRun;
import com.wisedata.core.entity.EtlNodeRun;
import lombok.Data;

import java.util.List;

@Data
public class JobDetailResponse {

    private EtlJobRun jobRun;
    private List<EtlNodeRun> nodeRuns;
}
