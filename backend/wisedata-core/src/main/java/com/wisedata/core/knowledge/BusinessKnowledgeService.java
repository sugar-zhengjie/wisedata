package com.wisedata.core.knowledge;

import com.wisedata.common.auth.ProjectPermission;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.VectorType;
import com.wisedata.core.auth.ProjectAuthorizationService;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.TermResolutionService;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.BizKnowledgeTerm;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.knowledge.dto.KnowledgeTermRequest;
import com.wisedata.core.mapper.BizKnowledgeTermMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 业务知识术语管理服务，负责术语 CRUD 与向量化检索。
 */
@Service
@RequiredArgsConstructor
public class BusinessKnowledgeService {

    private final BizKnowledgeTermMapper termMapper;
    private final DatasetService datasetService;
    private final AgentVectorStoreService vectorStoreService;
    private final ProjectAuthorizationService projectAuthorizationService;
    private final ObjectProvider<KnowledgeChunkStore> knowledgeChunkStore;
    private final TermResolutionService termResolutionService;

    /**
     * 查询全部业务知识术语。
     *
     * @return 术语列表，按 ID 降序
     */
    public List<BizKnowledgeTerm> list() {
        return termMapper.selectList(new LambdaQueryWrapper<BizKnowledgeTerm>()
                .eq(BizKnowledgeTerm::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(BizKnowledgeTerm::getId));
    }

    public com.wisedata.common.web.PageResult<BizKnowledgeTerm> page(com.wisedata.common.web.PageQuery query,
                                                                     String keyword) {
        LambdaQueryWrapper<BizKnowledgeTerm> wrapper = new LambdaQueryWrapper<BizKnowledgeTerm>()
                .eq(BizKnowledgeTerm::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(BizKnowledgeTerm::getId);
        com.wisedata.core.persistence.KeywordFilters.applyOrLike(
                wrapper, keyword, BizKnowledgeTerm::getTerm, BizKnowledgeTerm::getDefinition);
        return com.wisedata.core.persistence.MapperPage.select(termMapper, wrapper, query);
    }

    /**
     * 保存或更新业务知识术语并向量化。
     *
     * @param request 术语请求
     * @return 保存后的术语实体
     */
    @Transactional
    public BizKnowledgeTerm save(KnowledgeTermRequest request) {
        projectAuthorizationService.assertPermission(ProjectPermission.KNOWLEDGE_WRITE);
        String targetType = request.getTargetType() != null ? request.getTargetType() : "COLUMN";
        if ("COLUMN".equalsIgnoreCase(targetType)) {
            if (request.getDatasetId() == null) {
                throw new BizException("COLUMN 类型术语需选择数据集");
            }
            datasetService.assertWarehouseSemanticDataset(request.getDatasetId());
            if (!StringUtils.hasText(request.getColumnName())) {
                throw new BizException("COLUMN 类型术语需填写字段名");
            }
            boolean columnOk = datasetService.listColumns(request.getDatasetId()).stream()
                    .map(DsDatasetColumn::getColumnName)
                    .anyMatch(request.getColumnName()::equals);
            if (!columnOk) {
                throw new BizException("字段不存在于所选数据集");
            }
        }
        BizKnowledgeTerm entity = new BizKnowledgeTerm();
        entity.setId(request.getId());
        entity.setTerm(request.getTerm());
        entity.setDefinition(request.getDefinition());
        entity.setSynonyms(request.getSynonyms());
        entity.setMetricCode(request.getMetricCode());
        entity.setTargetType(targetType.toUpperCase());
        entity.setPriority(request.getPriority() != null ? request.getPriority() : 0);
        entity.setDatasetId(request.getDatasetId());
        entity.setColumnName(request.getColumnName());
        entity.setTableName(request.getTableName());
        entity.setAgentId(request.getAgentId() != null ? request.getAgentId() : "etl");
        entity.setEnabled(request.getEnabled());
        entity.setProjectId(ProjectContextHolder.requireProjectId());
        termResolutionService.validateTermBinding(entity);
        entity.setUpdatedAt(LocalDateTime.now());
        if (entity.getId() == null) {
            entity.setCreatedAt(LocalDateTime.now());
            termMapper.insert(entity);
        } else {
            termMapper.updateById(entity);
        }
        vectorize(entity);
        return entity;
    }

    /**
     * 单条术语写入向量库（供异步批量任务调用）。
     */
    public void reindexOne(BizKnowledgeTerm term) {
        vectorize(term);
    }

    public void delete(Long id) {
        projectAuthorizationService.assertPermission(ProjectPermission.KNOWLEDGE_WRITE);
        termMapper.deleteById(id);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("vectorType", VectorType.BUSINESS_TERM.name());
        metadata.put("businessTermId", id);
        vectorStoreService.deleteByMetadata(metadata);
    }

    /**
     * 相似度检索业务术语。
     *
     * @param query 查询文本
     * @param topK  返回条数上限
     * @return 匹配的文档列表
     */
    public List<Document> search(String query, int topK) {
        return search(query, topK, null);
    }

    /**
     * 按数据集优先检索业务术语。
     *
     * @param query     查询文本
     * @param topK      返回条数上限
     * @param datasetId 优先匹配的数据集 ID，可为 null
     * @return 匹配的文档列表
     */
    public List<Document> search(String query, int topK, Long datasetId) {
        int fetchSize = datasetId == null ? topK : topK * 2;
        List<Document> results = vectorStoreService.similaritySearch(
                query, fetchSize, Map.of("vectorType", VectorType.BUSINESS_TERM.name()));
        if (datasetId == null) {
            return results.stream().limit(topK).toList();
        }
        return results.stream()
                .sorted(Comparator.comparingInt((Document doc) -> scoreDatasetMatch(doc, datasetId)).reversed())
                .limit(topK)
                .toList();
    }

    /**
     * 为多数据集上下文合并检索术语。
     *
     * @param query      查询文本
     * @param topK       返回条数上限
     * @param datasetIds 数据集 ID 列表
     * @return 去重合并后的文档列表
     */
    public List<Document> searchForContext(String query, int topK, List<Long> datasetIds) {
        if (datasetIds == null || datasetIds.isEmpty()) {
            return search(query, topK);
        }
        Set<String> seen = new LinkedHashSet<>();
        List<Document> merged = new ArrayList<>();
        for (Long datasetId : datasetIds) {
            for (Document doc : search(query, topK, datasetId)) {
                String key = doc.getText() + "|" + doc.getMetadata();
                if (seen.add(key)) {
                    merged.add(doc);
                }
            }
        }
        if (merged.size() < topK) {
            for (Document doc : search(query, topK)) {
                String key = doc.getText() + "|" + doc.getMetadata();
                if (seen.add(key)) {
                    merged.add(doc);
                }
                if (merged.size() >= topK) {
                    break;
                }
            }
        }
        return merged.stream().limit(topK).toList();
    }

    /**
     * 计算文档与数据集的匹配得分。
     *
     * @param doc       向量文档
     * @param datasetId 目标数据集 ID
     * @return 得分，数据集精确匹配为 2，有字段映射为 1，否则为 0
     */
    private int scoreDatasetMatch(Document doc, Long datasetId) {
        Object value = doc.getMetadata().get("datasetId");
        if (value instanceof Number number && number.longValue() == datasetId) {
            return 2;
        }
        Object columnName = doc.getMetadata().get("columnName");
        return columnName != null && StringUtils.hasText(String.valueOf(columnName)) ? 1 : 0;
    }

    /**
     * 将术语内容写入向量库。
     *
     * @param term 业务术语实体
     */
    private void vectorize(BizKnowledgeTerm term) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("vectorType", VectorType.BUSINESS_TERM.name());
        metadata.put("businessTermId", term.getId());
        metadata.put("agentId", term.getAgentId());
        if (term.getDatasetId() != null) {
            metadata.put("datasetId", term.getDatasetId());
        }
        if (StringUtils.hasText(term.getColumnName())) {
            metadata.put("columnName", term.getColumnName());
        }
        if (StringUtils.hasText(term.getTableName())) {
            metadata.put("tableName", term.getTableName());
        }

        StringBuilder content = new StringBuilder();
        content.append("术语:").append(term.getTerm())
                .append("\n定义:").append(term.getDefinition());
        if (StringUtils.hasText(term.getSynonyms())) {
            content.append("\n同义词:").append(term.getSynonyms());
        }
        if (term.getDatasetId() != null || StringUtils.hasText(term.getColumnName()) || StringUtils.hasText(term.getTableName())) {
            content.append("\n映射:");
            if (term.getDatasetId() != null) {
                content.append(" datasetId=").append(term.getDatasetId());
            }
            if (StringUtils.hasText(term.getTableName())) {
                content.append(" 表=").append(term.getTableName());
            }
            if (StringUtils.hasText(term.getColumnName())) {
                content.append(" 字段=").append(term.getColumnName());
            }
        }
        String text = content.toString();
        vectorStoreService.upsert(new Document(text, metadata));
        metadata.put("projectId", ProjectContextHolder.requireProjectId());
        knowledgeChunkStore.ifAvailable(store -> store.upsertChunk(
                VectorType.BUSINESS_TERM.name(), "BIZ_TERM", term.getId(), 0, text, metadata));
    }
}
