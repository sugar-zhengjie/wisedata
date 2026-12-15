package com.wisedata.core.knowledge.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class KnowledgeUploadProgressResponse {

    private String uploadId;
    private int totalChunks;
    private int receivedChunks;
    private long totalSize;
    private long receivedBytes;
}