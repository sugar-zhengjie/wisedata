package com.wisedata.server.controller;



import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;

import com.wisedata.core.dataset.DatasetService;

import com.wisedata.core.dataset.dto.DatasetColumnRequest;
import com.wisedata.core.dataset.dto.DatasetRequest;

import com.wisedata.core.dataset.dto.ImportFileResult;
import com.wisedata.core.dataset.dto.RegisterOdsRequest;
import com.wisedata.core.dataset.dto.RegisterOdsResult;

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
    /**
     * @param scope 默认全部；{@code warehouse} 仅 ODS/DWD/DWS/DIM/ADS（业务语义/术语/问数下拉）
     */
    @GetMapping
    public R<PageResult<DsDataset>> list(@RequestParam(required = false) String scope,
                                         @RequestParam(required = false) String layer,
                                         @RequestParam(required = false) String keyword,
                                         @RequestParam(defaultValue = "1") Long page,
                                         @RequestParam(defaultValue = "20") Long size) {
        return R.ok(datasetService.page(PageQuery.of(page, size), scope, layer, keyword));
    }

    @GetMapping("/options")
    public R<List<DsDataset>> options(@RequestParam(defaultValue = "warehouse") String scope) {
        if ("warehouse".equalsIgnoreCase(scope) || "semantic".equalsIgnoreCase(scope)) {
            return R.ok(datasetService.listWarehouseSemantic());
        }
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

    public R<RegisterOdsResult> registerOds(@Valid @RequestBody RegisterOdsRequest request) {

        RegisterOdsResult result = datasetService.registerOds(request);

        schemaVectorService.reindexDataset(result.getDataset().getId());

        semanticDiscoverHook.afterDatasetReady(result.getDataset().getId(), "register-ods");

        return R.ok(result);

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

    public R<ImportFileResult> importCsv(@RequestParam("file") MultipartFile file,

                                  @RequestParam String code,

                                  @RequestParam String name,

                                  @RequestParam(required = false, defaultValue = "ODS") String layer,

                                  @RequestParam(required = false) String remark) throws Exception {

        ImportFileResult result = datasetService.importCsv(file, code, name, layer, remark);

        schemaVectorService.reindexDataset(result.getDataset().getId());

        semanticDiscoverHook.afterDatasetReady(result.getDataset().getId(), "import-csv");

        return R.ok(result);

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

    public R<ImportFileResult> importExcel(@RequestParam("file") MultipartFile file,

                                    @RequestParam String code,

                                    @RequestParam String name) throws Exception {

        ImportFileResult result = datasetService.importExcel(file, code, name);

        schemaVectorService.reindexDataset(result.getDataset().getId());

        semanticDiscoverHook.afterDatasetReady(result.getDataset().getId(), "import-excel");

        return R.ok(result);

    }



    /**
     * 触发数据集同步，成功后重建 schema 向量索引。
     *
     * @param id 数据集 ID
     * @return 同步日志
     */
    @PostMapping("/{id}/sync")

    public R<DsSyncLog> sync(@PathVariable Long id) {

        DsSyncLog log = datasetService.startSyncDataset(id);

        return R.ok(log);

    }



    /**
     * 最近一条同步日志（可轮询全量进度）。
     */
    @GetMapping("/{id}/sync-logs/latest")
    public R<DsSyncLog> latestSyncLog(@PathVariable Long id) {
        return R.ok(datasetService.latestSyncLog(id));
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



    /**
     * 删除数据集；默认同时删除数仓物理表（WAREHOUSE_TABLE）。
     *
     * @param id                数据集 ID
     * @param dropPhysicalTable 是否删除物理表
     */
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id,
                          @RequestParam(defaultValue = "true") boolean dropPhysicalTable) {
        datasetService.delete(id, dropPhysicalTable);
        return R.ok();
    }

}

