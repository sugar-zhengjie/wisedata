package com.wisedata.etl.flow.dto;

import lombok.Data;

import java.util.List;

@Data
public class EtlAiDraftRequest {

    private String message;
    private String name;
    private List<Long> datasetIds;
    private Long flowId;
}