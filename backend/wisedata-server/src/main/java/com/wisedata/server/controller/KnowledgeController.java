package com.wisedata.server.controller;



import com.wisedata.common.web.R;

import com.wisedata.core.entity.AiModelConfig;

import com.wisedata.core.entity.AgentKnowledgeDoc;

import com.wisedata.core.entity.BizKnowledgeTerm;

import com.wisedata.core.knowledge.BusinessKnowledgeService;

import com.wisedata.core.knowledge.DocumentKnowledgeService;

import com.wisedata.core.knowledge.SchemaVectorService;

import com.wisedata.core.knowledge.dto.KnowledgeTermRequest;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.model.AiModelRegistry;
import com.wisedata.core.model.ProjectModelBootstrapService;
import com.wisedata.core.model.dto.ModelConfigRequest;

import com.wisedata.core.util.SensitiveDataSanitizer;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.ai.document.Document;

import org.springframework.web.bind.annotation.*;

import org.springframework.web.multipart.MultipartFile;



import java.util.List;

import java.util.Map;



@RestController

@RequiredArgsConstructor

public class KnowledgeController {



    private final BusinessKnowledgeService businessKnowledgeService;

    private final DocumentKnowledgeService documentKnowledgeService;

    private final SchemaVectorService schemaVectorService;

    private final AiModelRegistry modelRegistry;

    private final ProjectModelBootstrapService projectModelBootstrapService;

    /**
     * 查询全部业务知识词条。
     *
     * @return 词条列表
     */
    @GetMapping("/api/knowledge/terms")

    public R<List<BizKnowledgeTerm>> listTerms() {

        return R.ok(businessKnowledgeService.list());

    }



    /**
     * 保存或更新业务知识词条。
     *
     * @param request 词条请求体
     * @return 保存后的词条
     */
    @PostMapping("/api/knowledge/terms")

    public R<BizKnowledgeTerm> saveTerm(@Valid @RequestBody KnowledgeTermRequest request) {

        return R.ok(businessKnowledgeService.save(request));

    }



    /**
     * 删除指定业务知识词条。
     *
     * @param id 词条 ID
     * @return 空成功响应
     */
    @DeleteMapping("/api/knowledge/terms/{id}")

    public R<Void> deleteTerm(@PathVariable Long id) {

        businessKnowledgeService.delete(id);

        return R.ok();

    }



    /**
     * 向量检索业务知识词条。
     *
     * @param q    查询文本
     * @param topK 返回条数上限，默认 5
     * @return 匹配的文档列表
     */
    @GetMapping("/api/knowledge/terms/search")

    public R<List<Document>> searchTerms(@RequestParam String q, @RequestParam(defaultValue = "5") int topK) {

        return R.ok(businessKnowledgeService.search(q, topK));

    }



    /**
     * 查询全部知识文档。
     *
     * @return 文档列表
     */
    @GetMapping("/api/knowledge/docs")

    public R<List<AgentKnowledgeDoc>> listDocs() {

        return R.ok(documentKnowledgeService.list());

    }



    /**
     * 上传知识文档并关联到指定 Agent。
     *
     * @param file    文档文件
     * @param agentId Agent 标识，默认 etl
     * @return 上传后的文档记录
     * @throws Exception 上传失败时抛出
     */
    @PostMapping("/api/knowledge/docs")

    public R<AgentKnowledgeDoc> uploadDoc(@RequestParam MultipartFile file,

                                          @RequestParam(defaultValue = "etl") String agentId) throws Exception {

        return R.ok(documentKnowledgeService.upload(file, agentId));

    }



    /**
     * 重建指定数据集的 schema 向量索引。
     *
     * @param datasetId 数据集 ID
     * @return 操作状态
     */
    @PostMapping("/api/knowledge/schema/reindex")

    public R<Map<String, String>> reindexSchema(@RequestParam Long datasetId) {

        schemaVectorService.reindexDataset(datasetId);

        return R.ok(Map.of("status", "success"));

    }



    /**
     * 向量检索 schema 知识。
     *
     * @param q    查询文本
     * @param topK 返回条数上限，默认 5
     * @return 匹配的文档列表
     */
    @GetMapping("/api/knowledge/schema/search")

    public R<List<Document>> searchSchema(@RequestParam String q, @RequestParam(defaultValue = "5") int topK) {

        return R.ok(schemaVectorService.search(q, topK));

    }



    /**
     * 查询全部 AI 模型配置，敏感字段已脱敏。
     *
     * @return 模型配置列表
     */
    @GetMapping("/api/models")

    public R<List<AiModelConfig>> listModels() {

        List<AiModelConfig> models = modelRegistry.list();

        models.forEach(SensitiveDataSanitizer::maskModel);

        return R.ok(models);

    }



    /**
     * 保存或更新 AI 模型配置，返回脱敏后的结果。
     *
     * @param request 模型配置请求体
     * @return 保存后的模型配置
     */
    @PostMapping("/api/models")

    public R<AiModelConfig> saveModel(@Valid @RequestBody ModelConfigRequest request) {

        return R.ok(SensitiveDataSanitizer.maskModel(modelRegistry.save(request)));

    }



    /**
     * 删除指定 AI 模型配置。
     *
     * @param id 模型配置 ID
     * @return 空成功响应
     */
    @DeleteMapping("/api/models/{id}")

    public R<Void> deleteModel(@PathVariable Long id) {

        modelRegistry.delete(id);

        return R.ok();

    }

    @GetMapping("/api/models/project-status")
    public R<Map<String, Object>> modelProjectStatus() {
        long projectId = ProjectContextHolder.requireProjectId();
        return R.ok(Map.of(
                "projectId", projectId,
                "configured", projectModelBootstrapService.hasAnyConfig(projectId)));
    }

  @PostMapping("/api/models/bootstrap-from-default")
    public R<Map<String, Object>> bootstrapModelsFromDefault() {
        long projectId = ProjectContextHolder.requireProjectId();
        int copied = projectModelBootstrapService.bootstrapFromDefaultProject(projectId);
        return R.ok(Map.of("projectId", projectId, "copied", copied));
    }

}

