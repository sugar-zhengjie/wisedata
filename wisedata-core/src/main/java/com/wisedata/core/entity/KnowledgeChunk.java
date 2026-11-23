package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("knowledge_chunk")
public class KnowledgeChunk {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String vectorType;
    private String sourceType;
    private Long sourceId;
    private Integer chunkNo;
    private String content;
    private String summary;
    private String contentHash;
    private String metadataJson;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}