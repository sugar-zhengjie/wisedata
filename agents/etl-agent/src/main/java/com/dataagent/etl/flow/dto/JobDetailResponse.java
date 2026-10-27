package com.dataagent.etl.flow.dto;

import com.dataagent.core.entity.EtlJobRun;
import com.dataagent.core.entity.EtlNodeRun;
import lombok.Data;

import java.util.List;

@Data
public class JobDetailResponse {

    private EtlJobRun jobRun;
    private List<EtlNodeRun> nodeRuns;
}
