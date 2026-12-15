package com.wisedata.core.knowledge.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class KnowledgeUploadInitResponse {

    private String uploadId;
    private int chunkSize;
    private int totalChunks;
}