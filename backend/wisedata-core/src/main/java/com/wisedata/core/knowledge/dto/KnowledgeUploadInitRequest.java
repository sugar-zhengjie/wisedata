package com.wisedata.core.knowledge.dto;

import lombok.Data;

@Data
public class KnowledgeUploadInitRequest {

    private String filename;
    private long totalSize;
    private String agentId;
}