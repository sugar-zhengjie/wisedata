package com.wisedata.core.knowledge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.entity.KnowledgeChunk;
import com.wisedata.core.mapper.KnowledgeChunkMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class KnowledgeChunkStore {

    private final KnowledgeChunkMapper chunkMapper;
    private final ChunkSummaryExtractor summaryExtractor;
    private final AgentVectorStoreService vectorStoreService;

    public KnowledgeChunk upsertChunk(String vectorType, String sourceType, Long sourceId, int chunkNo,
                                      String content, Map<String, Object> extraMeta) {
        KnowledgeChunk chunk = persistChunk(vectorType, sourceType, sourceId, chunkNo, content);
        vectorStoreService.upsert(toEmbeddingDocument(chunk, extraMeta));
        return chunk;
    }

    /**
     * 仅持久化分片正文，不触发 embedding（由调用方批量写入向量）。
     */
    public KnowledgeChunk persistChunk(String vectorType, String sourceType, Long sourceId, int chunkNo,
                                       String content) {
        long projectId = ProjectContextHolder.requireProjectId();
        String summary = summaryExtractor.summarize(vectorType, content);
        String hash = DigestUtils.md5DigestAsHex(content.getBytes(StandardCharsets.UTF_8));
        KnowledgeChunk existing = chunkMapper.selectOne(new LambdaQueryWrapper<KnowledgeChunk>()
                .eq(KnowledgeChunk::getProjectId, projectId)
                .eq(KnowledgeChunk::getSourceType, sourceType)
                .eq(KnowledgeChunk::getSourceId, sourceId)
                .eq(KnowledgeChunk::getChunkNo, chunkNo)
                .last("LIMIT 1"));
        KnowledgeChunk chunk = existing != null ? existing : new KnowledgeChunk();
        chunk.setProjectId(projectId);
        chunk.setVectorType(vectorType);
        chunk.setSourceType(sourceType);
        chunk.setSourceId(sourceId);
        chunk.setChunkNo(chunkNo);
        chunk.setContent(content);
        chunk.setSummary(summary);
        chunk.setContentHash(hash);
        chunk.setUpdatedAt(LocalDateTime.now());
        if (existing == null) {
            chunk.setCreatedAt(LocalDateTime.now());
            chunkMapper.insert(chunk);
        } else {
            chunkMapper.updateById(chunk);
        }
        return chunk;
    }

    public Document toEmbeddingDocument(KnowledgeChunk chunk, Map<String, Object> extraMeta) {
        String summary = chunk.getSummary() != null ? chunk.getSummary() : "";
        String content = chunk.getContent() != null ? chunk.getContent() : "";
        Map<String, Object> metadata = new HashMap<>();
        if (extraMeta != null) {
            metadata.putAll(extraMeta);
        }
        metadata.put("projectId", chunk.getProjectId());
        metadata.put("vectorType", chunk.getVectorType());
        metadata.put("chunkId", chunk.getId());
        metadata.put("summary", summary);
        metadata.put("sourceType", chunk.getSourceType());
        metadata.put("sourceId", chunk.getSourceId());
        return new Document(summary + "\n" + content, metadata);
    }
}