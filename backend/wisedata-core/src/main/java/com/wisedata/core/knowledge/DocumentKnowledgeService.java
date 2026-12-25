package com.wisedata.core.knowledge;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.VectorType;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.config.KnowledgeProperties;
import com.wisedata.core.entity.AgentKnowledgeDoc;
import com.wisedata.core.mapper.AgentKnowledgeDocMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * 文档知识库服务，支持上传、分块向量化与检索。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentKnowledgeService {

    private final AgentKnowledgeDocMapper docMapper;
    private final AgentVectorStoreService vectorStoreService;
    private final KnowledgeChunkStore knowledgeChunkStore;
    private final TokenTextSplitter tokenTextSplitter;
    private final KnowledgeProperties knowledgeProperties;

    @Qualifier("knowledgeDocExecutor")
    private final Executor knowledgeDocExecutor;

    /**
     * 查询全部知识文档记录。
     *
     * @return 文档列表，按 ID 降序
     */
    public List<AgentKnowledgeDoc> list() {
        return docMapper.selectList(new LambdaQueryWrapper<AgentKnowledgeDoc>()
                .eq(AgentKnowledgeDoc::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(AgentKnowledgeDoc::getId));
    }

    public com.wisedata.common.web.PageResult<AgentKnowledgeDoc> page(com.wisedata.common.web.PageQuery query) {
        return com.wisedata.core.persistence.MapperPage.select(docMapper, new LambdaQueryWrapper<AgentKnowledgeDoc>()
                .eq(AgentKnowledgeDoc::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(AgentKnowledgeDoc::getId), query);
    }

    /**
     * 小文件 multipart 直传（同步向量化）。
     */
    @Transactional
    public AgentKnowledgeDoc upload(MultipartFile file, String agentId) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new BizException("upload file is required");
        }
        if (file.getSize() > knowledgeProperties.getDirectMultipartMaxBytes()) {
            throw new BizException(
                    "file too large for direct upload; use chunked API (max direct "
                            + knowledgeProperties.getDirectMultipartMaxBytes()
                            + " bytes)");
        }
        if (file.getSize() > knowledgeProperties.getMaxFileBytes()) {
            throw new BizException("file exceeds max size: " + knowledgeProperties.getMaxFileBytes() + " bytes");
        }
        Path dir = Path.of(knowledgeProperties.getStoragePath());
        Files.createDirectories(dir);
        String safeName = Path.of(file.getOriginalFilename()).getFileName().toString();
        Path target = dir.resolve(System.currentTimeMillis() + "_" + safeName);
        file.transferTo(target);
        return ingestSync(target, safeName, agentId);
    }

    /**
     * 分片合并后的文件：登记记录并异步向量化。
     */
    @Transactional
    public AgentKnowledgeDoc registerAndVectorizeAsync(Path storagePath, String filename, String agentId) {
        AgentKnowledgeDoc doc = insertProcessingDoc(filename, storagePath.toString(), agentId);
        long docId = doc.getId();
        knowledgeDocExecutor.execute(() -> vectorizeSafe(docId));
        return doc;
    }

    private void vectorizeSafe(long docId) {
        try {
            vectorizeDocument(docId);
        } catch (Exception e) {
            log.error("knowledge doc vectorize failed id={}", docId, e);
            AgentKnowledgeDoc failed = docMapper.selectById(docId);
            if (failed != null) {
                failed.setStatus("FAILED");
                failed.setUpdatedAt(LocalDateTime.now());
                docMapper.updateById(failed);
            }
        }
    }

    @Transactional
    protected AgentKnowledgeDoc ingestSync(Path target, String filename, String agentId) {
        AgentKnowledgeDoc doc = insertProcessingDoc(filename, target.toString(), agentId);
        vectorizeDocument(doc.getId());
        return docMapper.selectById(doc.getId());
    }

    @Transactional
    public void vectorizeDocument(long docId) {
        AgentKnowledgeDoc doc = docMapper.selectById(docId);
        if (doc == null) {
            throw new BizException("document not found: " + docId);
        }
        Path target = Path.of(doc.getStoragePath());
        try {
            TikaDocumentReader reader = new TikaDocumentReader(new FileSystemResource(target));
            List<Document> docs = reader.get();
            List<Document> chunks = tokenTextSplitter.apply(docs);
            int no = 0;
            for (Document chunk : chunks) {
                Map<String, Object> metadata = new HashMap<>(chunk.getMetadata());
                metadata.put("vectorType", VectorType.AGENT_DOC.name());
                metadata.put("agentKnowledgeId", doc.getId());
                metadata.put("agentId", doc.getAgentId());
                metadata.put("projectId", doc.getProjectId());
                knowledgeChunkStore.upsertChunk(
                        VectorType.AGENT_DOC.name(),
                        "AGENT_DOC",
                        doc.getId(),
                        no++,
                        chunk.getText(),
                        metadata);
            }
            doc.setChunkCount(chunks.size());
            doc.setStatus("SUCCESS");
        } catch (Exception e) {
            doc.setStatus("FAILED");
            throw new BizException("document vectorize failed: " + e.getMessage());
        } finally {
            doc.setUpdatedAt(LocalDateTime.now());
            docMapper.updateById(doc);
        }
    }

    private AgentKnowledgeDoc insertProcessingDoc(String filename, String storagePath, String agentId) {
        AgentKnowledgeDoc doc = new AgentKnowledgeDoc();
        doc.setFilename(filename);
        doc.setStoragePath(storagePath);
        doc.setAgentId(agentId != null ? agentId : "etl");
        doc.setProjectId(ProjectContextHolder.requireProjectId());
        doc.setStatus("PROCESSING");
        doc.setCreatedAt(LocalDateTime.now());
        doc.setUpdatedAt(LocalDateTime.now());
        docMapper.insert(doc);
        return doc;
    }

    /**
     * 按 Agent 过滤检索文档知识片段。
     */
    public List<Document> search(String query, int topK, String agentId) {
        Map<String, Object> filter = new HashMap<>();
        filter.put("vectorType", VectorType.AGENT_DOC.name());
        filter.put("projectId", ProjectContextHolder.requireProjectId());
        if (agentId != null) {
            filter.put("agentId", agentId);
        }
        return vectorStoreService.similaritySearch(query, topK, filter);
    }
}