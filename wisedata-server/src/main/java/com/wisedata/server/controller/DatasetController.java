package com.wisedata.server.controller;



import com.wisedata.common.web.R;

import com.wisedata.core.dataset.DatasetService;

import com.wisedata.core.dataset.dto.DatasetColumnRequest;
import com.wisedata.core.dataset.dto.DatasetRequest;

import com.wisedata.core.dataset.dto.RegisterOdsRequest;

import com.wisedata.core.datasource.model.QueryResult;

import com.wisedata.core.entity.DsDataset;

import com.wisedata.core.entity.DsDatasetColumn;

import com.wisedata.core.entity.DsSyncLog;

import com.wisedata.core.knowledge.SchemaVectorService;
import com.wisedata.server.config.DatasetSemanticDiscoverHook;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

import org.springframework.web.multipart.MultipartFile;



import java.util.List;



@RestController

@RequestMapping("/api/datasets")

@RequiredArgsConstructor

public class DatasetController {



    private final DatasetService datasetService;

    private final SchemaVectorService schemaVectorService;

    private final DatasetSemanticDiscoverHook semanticDiscoverHook;



    /**
     * 查询全部数据集列表。
     *
     * @return 数据集列表
     */
    @GetMapping

    public R<List<DsDataset>> list() {

        return R.ok(datasetService.list());

    }



    /**
     * 根据 ID 获取单个数据集。
     *
     * @param id 数据集 ID
     * @return 数据集详情
     */
    @GetMapping("/{id}")

    public R<DsDataset> get(@PathVariable Long id) {

        return R.ok(datasetService.getById(id));

    }



    /**
     * 获取指定数据集的列定义列表。
     *
     * @param id 数据集 ID
     * @return 列定义列表
     */
    @PutMapping("/{id}/columns")
    public R<List<DsDatasetColumn>> replaceColumns(@PathVariable Long id,
                                                   @RequestBody List<DatasetColumnRequest> columns) {
        return R.ok(datasetService.replaceColumns(id, columns));
    }

    @GetMapping("/{id}/columns")

    public R<List<DsDatasetColumn>> columns(@PathVariable Long id) {

        return R.ok(datasetService.listColumns(id));

    }



    /**
     * 保存或更新数据集，有列信息时自动重建 schema 向量索引。
     *
     * @param request 数据集请求体
     * @return 保存后的数据集
     */
    @PostMapping

    public R<DsDataset> save(@Valid @RequestBody DatasetRequest request) {

        DsDataset dataset = datasetService.save(request);

        if (!datasetService.listColumns(dataset.getId()).isEmpty()) {

            schemaVectorService.reindexDataset(dataset.getId());

            semanticDiscoverHook.afterDatasetReady(dataset.getId(), "dataset-save");

        }

        return R.ok(dataset);

    }



    /**
     * 注册 ODS 层数据集并重建 schema 向量索引。
     *
     * @param request ODS 注册请求体
     * @return 注册后的数据集
     */
    @PostMapping("/register-ods")

    public R<DsDataset> registerOds(@Valid @RequestBody RegisterOdsRequest request) {

        DsDataset dataset = datasetService.registerOds(request);

        schemaVectorService.reindexDataset(dataset.getId());

        semanticDiscoverHook.afterDatasetReady(dataset.getId(), "register-ods");

        return R.ok(dataset);

    }



    /**
     * 从 CSV 文件导入数据集并重建 schema 向量索引。
     *
     * @param file   CSV 文件
     * @param code   数据集编码
     * @param name   数据集名称
     * @param layer  数据层级，默认 ODS
     * @param remark 备注
     * @return 导入后的数据集
     * @throws Exception 导入失败时抛出
     */
    @PostMapping(value = "/import/csv", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)

    public R<DsDataset> importCsv(@RequestParam("file") MultipartFile file,

                                  @RequestParam String code,

                                  @RequestParam String name,

                                  @RequestParam(required = false, defaultValue = "ODS") String layer,

                                  @RequestParam(required = false) String remark) throws Exception {

        DsDataset dataset = datasetService.importCsv(file, code, name, layer, remark);

        schemaVectorService.reindexDataset(dataset.getId());

        semanticDiscoverHook.afterDatasetReady(dataset.getId(), "import-csv");

        return R.ok(dataset);

    }



    /**
     * 从 Excel 文件导入数据集并重建 schema 向量索引。
     *
     * @param file Excel 文件
     * @param code 数据集编码
     * @param name 数据集名称
     * @return 导入后的数据集
     * @throws Exception 导入失败时抛出
     */
    @PostMapping("/import/excel")

    public R<DsDataset> importExcel(@RequestParam("file") MultipartFile file,

                                    @RequestParam String code,

                                    @RequestParam String name) throws Exception {

        DsDataset dataset = datasetService.importExcel(file, code, name);

        schemaVectorService.reindexDataset(dataset.getId());

        semanticDiscoverHook.afterDatasetReady(dataset.getId(), "import-excel");

        return R.ok(dataset);

    }



    /**
     * 触发数据集同步，成功后重建 schema 向量索引。
     *
     * @param id 数据集 ID
     * @return 同步日志
     */
    @PostMapping("/{id}/sync")

    public R<DsSyncLog> sync(@PathVariable Long id) {

        DsSyncLog log = datasetService.syncDataset(id);

        if ("SUCCESS".equals(log.getStatus())) {

            schemaVectorService.reindexDataset(id);

            semanticDiscoverHook.afterDatasetReady(id, "sync");

        }

        return R.ok(log);

    }



    /**
     * 预览数据集内容。
     *
     * @param id    数据集 ID
     * @param limit 预览行数上限，默认 100
     * @return 查询结果
     */
    @GetMapping("/{id}/preview")

    public R<QueryResult> preview(@PathVariable Long id, @RequestParam(defaultValue = "100") int limit) {

        return R.ok(datasetService.previewDataset(id, limit));

    }

}

