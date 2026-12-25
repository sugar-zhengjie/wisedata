package com.wisedata.server.controller;



import com.wisedata.common.exception.BizException;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;

import com.wisedata.core.entity.AiModelConfig;

import com.wisedata.core.entity.AgentKnowledgeDoc;

import com.wisedata.core.entity.BizKnowledgeTerm;

import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.knowledge.BusinessKnowledgeService;
import com.wisedata.core.knowledge.BusinessTermReindexService;

import com.wisedata.core.knowledge.DocumentKnowledgeService;

import com.wisedata.core.knowledge.KnowledgeDocChunkUploadService;

import com.wisedata.core.knowledge.SchemaVectorService;

import com.wisedata.core.knowledge.dto.KnowledgeTermRequest;

import com.wisedata.core.knowledge.dto.KnowledgeUploadInitRequest;

import com.wisedata.core.knowledge.dto.KnowledgeUploadInitResponse;

import com.wisedata.core.knowledge.dto.KnowledgeUploadProgressResponse;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.model.AiModelRegistry;
import com.wisedata.core.model.ModelConnectivityService;
import com.wisedata.core.model.ProjectModelBootstrapService;
import com.wisedata.core.model.dto.ModelConfigRequest;
import com.wisedata.core.model.dto.ModelTestResult;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.ai.document.Document;

import org.springframework.http.MediaType;

import org.springframework.web.bind.annotation.*;

import org.springframework.web.multipart.MultipartFile;



import jakarta.servlet.http.HttpServletRequest;

import java.io.IOException;

import java.util.List;

import java.util.Map;



@RestController

@RequiredArgsConstructor

public class KnowledgeController {



    private final DatasetService datasetService;
    private final BusinessKnowledgeService businessKnowledgeService;
    private final BusinessTermReindexService businessTermReindexService;
    private final DocumentKnowledgeService documentKnowledgeService;

    private final KnowledgeDocChunkUploadService knowledgeDocChunkUploadService;

    private final SchemaVectorService schemaVectorService;

    private final AiModelRegistry modelRegistry;

    private final ModelConnectivityService modelConnectivityService;

    private final ProjectModelBootstrapService projectModelBootstrapService;

    /**
     * 查询全部业务知识词条。
     *
     * @return 词条列表
     */
    @GetMapping("/api/knowledge/terms")

    public R<PageResult<BizKnowledgeTerm>> listTerms(@RequestParam(defaultValue = "1") Long page,
                                                     @RequestParam(defaultValue = "20") Long size,
                                                     @RequestParam(required = false) String keyword) {

        return R.ok(businessKnowledgeService.page(PageQuery.of(page, size), keyword));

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
     * 将当前项目全部业务术语重新向量化（MySQL 已有记录、向量库缺失时一键补齐）。
     */
    @PostMapping("/api/knowledge/terms/reindex")
    public R<Map<String, Object>> reindexAllTerms() {
        return R.ok(businessTermReindexService.enqueueAsync("ui"));
    }


    /**
     * 查询全部知识文档。
     *
     * @return 文档列表
     */
    @GetMapping("/api/knowledge/docs")

    public R<PageResult<AgentKnowledgeDoc>> listDocs(@RequestParam(defaultValue = "1") Long page,
                                                     @RequestParam(defaultValue = "20") Long size) {

        return R.ok(documentKnowledgeService.page(PageQuery.of(page, size)));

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
     * 初始化大文件分片上传会话。
     */
    @PostMapping("/api/knowledge/docs/uploads")
    public R<KnowledgeUploadInitResponse> initDocUpload(@RequestBody KnowledgeUploadInitRequest request) {
        return R.ok(knowledgeDocChunkUploadService.init(request));
    }



    /**
     * 上传单个分片（application/octet-stream 原始字节）。
     */
    @PutMapping(value = "/api/knowledge/docs/uploads/{uploadId}/chunks/{chunkIndex}",
            consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public R<KnowledgeUploadProgressResponse> uploadDocChunk(@PathVariable String uploadId,
                                                             @PathVariable int chunkIndex,
                                                             HttpServletRequest request) throws IOException {
        long len = request.getContentLengthLong();
        if (len < 0) {
            throw new BizException("Content-Length is required for chunk upload");
        }
        return R.ok(knowledgeDocChunkUploadService.uploadChunk(
                uploadId,
                chunkIndex,
                request.getInputStream(),
                len));
    }



    /**
     * 合并分片并异步向量化。
     */
    @PostMapping("/api/knowledge/docs/uploads/{uploadId}/complete")
    public R<AgentKnowledgeDoc> completeDocUpload(@PathVariable String uploadId) {
        return R.ok(knowledgeDocChunkUploadService.complete(uploadId));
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
     * 查询全部 AI 模型配置，回显解密后的 API Key。
     *
     * @return 模型配置列表
     */
    @GetMapping("/api/models")

    public R<List<AiModelConfig>> listModels() {

        List<AiModelConfig> models = modelRegistry.list();

        models.forEach(modelRegistry::revealApiKey);

        return R.ok(models);

    }



    /**
     * 保存或更新 AI 模型配置，返回结果中带明文 API Key。
     *
     * @param request 模型配置请求体
     * @return 保存后的模型配置
     */
    @PostMapping("/api/models")

    public R<AiModelConfig> saveModel(@Valid @RequestBody ModelConfigRequest request) {

        return R.ok(modelRegistry.revealApiKey(modelRegistry.save(request)));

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

    /**
     * 按模型类型探测已保存配置能否调用上游模型。
     *
     * @param id 模型配置 ID
     * @return 调用摘要
     */
    @PostMapping("/api/models/{id}/test")

    public R<ModelTestResult> testModel(@PathVariable Long id) {

        return R.ok(modelConnectivityService.test(id));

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

