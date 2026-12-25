package com.wisedata.etl.flow.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class EtlNodeSchemaLineageDto {
    private String nodeKey;
    private String nodeName;
    private String nodeType;
    private List<EtlUpstreamSchemaDto> inputs;
    private List<EtlSchemaColumnDto> outputs;
}