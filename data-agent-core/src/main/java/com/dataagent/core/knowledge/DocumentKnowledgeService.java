package com.dataagent.core.knowledge;

import com.dataagent.common.enums.VectorType;
import com.dataagent.common.exception.BizException;
import com.dataagent.core.entity.AgentKnowledgeDoc;
import com.dataagent.core.mapper.AgentKnowledgeDocMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.beans.factory.annotation.Value;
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

/**
 * 文档知识库服务，支持上传、分块向量化与检索。
 */
@Service
@RequiredArgsConstructor
public class DocumentKnowledgeService {

    private final AgentKnowledgeDocMapper docMapper;
    private final AgentVectorStoreService vectorStoreService;
    private final TokenTextSplitter tokenTextSplitter;

    @Value("${data-agent.knowledge.storage-path:./data/knowledge}")
    private String storagePath;

    /**
     * 查询全部知识文档记录。
     *
     * @return 文档列表，按 ID 降序
     */
    public List<AgentKnowledgeDoc> list() {
        return docMapper.selectList(new LambdaQueryWrapper<AgentKnowledgeDoc>().orderByDesc(AgentKnowledgeDoc::getId));
    }

    /**
     * 上传文档并分块写入向量库。
     *
     * @param file    上传文件
     * @param agentId Agent ID，为空时使用 etl
     * @return 文档记录
     * @throws Exception 文件读写异常
     */
    @Transactional
    public AgentKnowledgeDoc upload(MultipartFile file, String agentId) throws Exception {
        Path dir = Path.of(storagePath);
        Files.createDirectories(dir);
        Path target = dir.resolve(System.currentTimeMillis() + "_" + file.getOriginalFilename());
        file.transferTo(target);

        AgentKnowledgeDoc doc = new AgentKnowledgeDoc();
        doc.setFilename(file.getOriginalFilename());
        doc.setStoragePath(target.toString());
        doc.setAgentId(agentId != null ? agentId : "etl");
        doc.setStatus("PROCESSING");
        doc.setCreatedAt(LocalDateTime.now());
        doc.setUpdatedAt(LocalDateTime.now());
        docMapper.insert(doc);

        try {
            TikaDocumentReader reader = new TikaDocumentReader(new FileSystemResource(target));
            List<Document> docs = reader.get();
            List<Document> chunks = tokenTextSplitter.apply(docs);
            for (Document chunk : chunks) {
                Map<String, Object> metadata = new HashMap<>(chunk.getMetadata());
                metadata.put("vectorType", VectorType.AGENT_DOC.name());
                metadata.put("agentKnowledgeId", doc.getId());
                metadata.put("agentId", doc.getAgentId());
                vectorStoreService.add(new Document(chunk.getText(), metadata));
            }
            doc.setChunkCount(chunks.size());
            doc.setStatus("SUCCESS");
        } catch (Exception e) {
            doc.setStatus("FAILED");
            throw new BizException("document vectorize failed: " + e.getMessage());
        }
        doc.setUpdatedAt(LocalDateTime.now());
        docMapper.updateById(doc);
        return doc;
    }

    /**
     * 按 Agent 过滤检索文档知识片段。
     *
     * @param query   查询文本
     * @param topK    返回条数上限
     * @param agentId Agent ID，可为 null 表示不限
     * @return 匹配的文档列表
     */
    public List<Document> search(String query, int topK, String agentId) {
        Map<String, Object> filter = new HashMap<>();
        filter.put("vectorType", VectorType.AGENT_DOC.name());
        if (agentId != null) {
            filter.put("agentId", agentId);
        }
        return vectorStoreService.similaritySearch(query, topK, filter);
    }
}
