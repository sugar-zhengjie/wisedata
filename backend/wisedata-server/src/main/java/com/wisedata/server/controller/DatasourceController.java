package com.wisedata.server.controller;



import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;

import com.wisedata.core.datasource.DatasourceService;

import com.wisedata.core.datasource.dto.DatasourceRequest;

import com.wisedata.core.entity.DsDatasource;

import com.wisedata.core.util.SensitiveDataSanitizer;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;



import java.util.List;

import java.util.Map;



@RestController

@RequestMapping("/api/datasources")

@RequiredArgsConstructor

public class DatasourceController {



    private final DatasourceService datasourceService;



    /**
     * 查询全部数据源列表，敏感字段已脱敏。
     *
     * @return 数据源列表
     */
    @GetMapping

    public R<PageResult<DsDatasource>> list(@RequestParam(defaultValue = "1") Long page,
                                             @RequestParam(defaultValue = "20") Long size,
                                             @RequestParam(required = false) String keyword) {

        PageResult<DsDatasource> result = datasourceService.page(PageQuery.of(page, size), keyword);

        result.getRecords().forEach(SensitiveDataSanitizer::maskDatasource);

        return R.ok(result);

    }



    /**
     * 根据 ID 获取数据源详情，敏感字段已脱敏。
     *
     * @param id 数据源 ID
     * @return 数据源详情
     */
    @GetMapping("/{id}")

    public R<DsDatasource> get(@PathVariable Long id) {

        return R.ok(SensitiveDataSanitizer.maskDatasource(datasourceService.getById(id)));

    }



    /**
     * 保存或更新数据源，返回脱敏后的结果。
     *
     * @param request 数据源请求体
     * @return 保存后的数据源
     */
    @PostMapping

    public R<DsDatasource> save(@Valid @RequestBody DatasourceRequest request) {

        return R.ok(SensitiveDataSanitizer.maskDatasource(datasourceService.save(request)));

    }



    /**
     * 删除指定数据源。
     *
     * @param id 数据源 ID
     * @return 空成功响应
     */
    @DeleteMapping("/{id}")

    public R<Void> delete(@PathVariable Long id) {

        datasourceService.delete(id);

        return R.ok();

    }



    /**
     * 使用请求体中的连接信息测试数据源连通性。
     *
     * @param request 数据源连接信息
     * @return 包含 success 字段的测试结果
     */
    @PostMapping("/test")

    public R<Map<String, Boolean>> test(@Valid @RequestBody DatasourceRequest request) {

        return R.ok(Map.of("success", datasourceService.testConnection(request)));

    }



    /**
     * 根据已保存的数据源 ID 测试连通性。
     *
     * @param id 数据源 ID
     * @return 包含 success 字段的测试结果
     */
    @PostMapping("/{id}/test")

    public R<Map<String, Boolean>> testById(@PathVariable Long id) {

        return R.ok(Map.of("success", datasourceService.testConnection(id)));

    }



    /**
     * 列出数据源下的表名。
     *
     * @param id     数据源 ID
     * @param schema 可选 schema 名称
     * @return 表名列表
     */
    @GetMapping("/{id}/tables")

    public R<PageResult<String>> tables(@PathVariable Long id,
                                        @RequestParam(required = false) String schema,
                                        @RequestParam(defaultValue = "1") Long page,
                                        @RequestParam(defaultValue = "20") Long size) {

        return R.ok(datasourceService.pageTables(id, schema, PageQuery.of(page, size)));

    }

}

