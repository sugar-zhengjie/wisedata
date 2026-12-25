package com.wisedata.etl.flow.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class EtlFlowSchemaLineageResponse {
    private boolean cyclic;
    private String message;
    private List<EtlNodeSchemaLineageDto> nodes;
}