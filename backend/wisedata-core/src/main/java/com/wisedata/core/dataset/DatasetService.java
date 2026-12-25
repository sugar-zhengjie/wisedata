package com.wisedata.core.dataset;



import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.DatasetLayer;

import com.wisedata.common.enums.StorageType;

import com.wisedata.common.enums.SyncTriggerType;

import com.wisedata.common.exception.BizException;

import com.wisedata.common.util.ColumnNameNormalizer;
import com.wisedata.common.util.ColumnNameNormalizer.ColumnMapping;
import com.wisedata.common.util.SqlIdentifierValidator;

import com.wisedata.core.datasource.DataSourceConnector;

import com.wisedata.core.datasource.DataSourceConnectorFactory;

import com.wisedata.core.datasource.model.ColumnSchema;

import com.wisedata.core.datasource.model.QueryResult;

import com.wisedata.core.datasource.model.TableSchema;

import com.wisedata.core.dataset.dto.DatasetColumnRequest;

import com.wisedata.core.dataset.dto.DatasetRequest;

import com.wisedata.core.dataset.dto.RegisterOdsRequest;
import com.wisedata.core.dataset.dto.ImportFileResult;
import com.wisedata.core.dataset.dto.RegisterOdsResult;

import com.wisedata.core.entity.DsDataset;

import com.wisedata.core.entity.DsDatasetColumn;

import com.wisedata.core.entity.DsSyncLog;

import com.wisedata.core.entity.DsSyncTask;

import com.wisedata.core.mapper.DsDatasetColumnMapper;

import com.wisedata.core.mapper.DsDatasetMapper;

import com.wisedata.core.mapper.DsSyncLogMapper;

import com.wisedata.core.mapper.DsSyncTaskMapper;

import com.wisedata.core.warehouse.WarehouseConnectorProvider;

import com.wisedata.core.warehouse.WarehouseDatasetService;

import com.wisedata.core.warehouse.WarehouseTableNaming;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import com.fasterxml.jackson.core.JsonProcessingException;

import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.util.StringUtils;

import org.springframework.web.multipart.MultipartFile;



import java.time.LocalDateTime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

import java.util.LinkedHashMap;

import java.util.LinkedHashSet;

import java.util.List;

import java.util.Map;

import java.util.Set;

import java.util.stream.Collectors;



/**
 * 数据集管理服务，提供 CRUD、同步、导入及数仓读写等能力。
 */
@Slf4j
@Service

@RequiredArgsConstructor

public class DatasetService {



    private static final long MAX_UPLOAD_BYTES = 50L * 1024 * 1024;

    private static final int MAX_IMPORT_ROWS = 500_000;

    private static final int ODS_REGISTER_SAMPLE_ROWS = 10;

    private final DsDatasetMapper datasetMapper;

    private final DsDatasetColumnMapper columnMapper;

    private final DsSyncTaskMapper syncTaskMapper;

    private final DsSyncLogMapper syncLogMapper;

    private final DataSourceConnectorFactory connectorFactory;

    private final WarehouseDatasetService warehouseDatasetService;

    private final WarehouseConnectorProvider warehouseConnectorProvider;

    private final com.wisedata.core.project.PlatformProjectService platformProjectService;

    private final com.wisedata.core.auth.ProjectAuthorizationService projectAuthorizationService;

    private final com.wisedata.core.warehouse.WarehouseSchemaAlterService warehouseSchemaAlterService;

    private final org.springframework.beans.factory.ObjectProvider<com.wisedata.core.knowledge.SchemaVectorService> schemaVectorService;

    private final ObjectMapper objectMapper;

    private final ObjectProvider<DatasetSyncWorker> datasetSyncWorker;



    /**
     * 查询全部数据集，按 ID 降序排列。
     *
     * @return 数据集列表
     */
    public List<DsDataset> list() {

        return datasetMapper.selectList(new LambdaQueryWrapper<DsDataset>()
                .eq(DsDataset::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(DsDataset::getId));

    }

    /**
     * 分页查询数据集；scope=warehouse 仅 ODS/DWD/DWS/DIM/ADS。
     */
    public com.wisedata.common.web.PageResult<DsDataset> page(com.wisedata.common.web.PageQuery query, String scope,
                                                              String layer, String keyword) {
        var wrapper = new LambdaQueryWrapper<DsDataset>()
                .eq(DsDataset::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(DsDataset::getId);
        if ("warehouse".equalsIgnoreCase(scope) || "semantic".equalsIgnoreCase(scope)) {
            wrapper.in(DsDataset::getLayer, "ODS", "DWD", "DWS", "DIM", "ADS");
        }
        if (layer != null && !layer.isBlank() && !"ALL".equalsIgnoreCase(layer.trim())
                && !"__ALL__".equalsIgnoreCase(layer.trim())) {
            wrapper.eq(DsDataset::getLayer, layer.trim().toUpperCase());
        }
        com.wisedata.core.persistence.KeywordFilters.applyOrLike(
                wrapper, keyword, DsDataset::getCode, DsDataset::getName, DsDataset::getStorageRef);
        return com.wisedata.core.persistence.MapperPage.select(datasetMapper, wrapper, query);
    }

    /**
     * 数仓业务分层（ODS/DWD/DWS/DIM/ADS），不含 ETL 流程节点中间表。
     */
    public List<DsDataset> listWarehouseSemantic() {
        return list().stream()
                .filter(d -> DatasetLayer.isWarehouseSemanticLayer(d.getLayer()))
                .toList();
    }

    /**
     * 校验数据集可用于业务术语、语义绑定、问数等（禁止 layer=etl 的流程中间表）。
     */
    public void assertWarehouseSemanticDataset(Long datasetId) {
        if (datasetId == null) {
            return;
        }
        DsDataset ds = getById(datasetId);
        if (!DatasetLayer.isWarehouseSemanticLayer(ds.getLayer())) {
            throw new BizException(
                    "数据集「" + ds.getName() + "」为 ETL 流程中间结果，不可用于业务术语、语义模型或问数；"
                            + "请使用输出节点入仓的 ODS/DWD/DWS/DIM/ADS 数据集");
        }
    }



    /**
     * 根据 ID 获取数据集，不存在则抛出业务异常。
     *
     * @param id 数据集 ID
     * @return 数据集实体
     */
    public DsDataset getById(Long id) {

        DsDataset ds = datasetMapper.selectById(id);

        if (ds == null) {

            throw new BizException("dataset not found");

        }
        assertProjectAccess(ds);

        return ds;

    }



    /**
     * 查询指定数据集的列定义，按序号升序排列。
     *
     * @param datasetId 数据集 ID
     * @return 列定义列表
     */
    public List<DsDatasetColumn> listColumns(Long datasetId) {

        return columnMapper.selectList(new LambdaQueryWrapper<DsDatasetColumn>()

                .eq(DsDatasetColumn::getDatasetId, datasetId)

                .orderByAsc(DsDatasetColumn::getOrdinalPos));

    }

    /**
     * 问数/探索：优先用已登记列；若无元数据则从数仓表结构探测（避免「已入仓但未同步列」导致问数失败）。
     */
    public List<DsDatasetColumn> listColumnsForAnalytics(Long datasetId) {
        List<DsDatasetColumn> cols = listColumns(datasetId);
        if (!cols.isEmpty()) {
            return cols;
        }
        try {
            DsDataset ds = getById(datasetId);
            String table = resolveWarehouseTable(ds);
            TableSchema schema = warehouseDatasetService.warehouse().readSchema(table);
            if (schema.getColumns() == null || schema.getColumns().isEmpty()) {
                return List.of();
            }
            List<DsDatasetColumn> probed = new ArrayList<>();
            int pos = 0;
            for (ColumnSchema col : schema.getColumns()) {
                if (!StringUtils.hasText(col.getName())) {
                    continue;
                }
                DsDatasetColumn dc = new DsDatasetColumn();
                dc.setDatasetId(datasetId);
                dc.setColumnName(col.getName());
                dc.setColumnType(col.getType());
                dc.setNullableFlag(col.isNullable());
                dc.setOrdinalPos(pos++);
                probed.add(dc);
            }
            return probed;
        } catch (RuntimeException ex) {
            log.debug("probe warehouse columns for analytics failed datasetId={}: {}", datasetId, ex.getMessage());
            return List.of();
        }
    }

    /**
     * 在当前项目内按数据集编码查找（规范化后直查库，避免 list 缓存/竞态导致误判不存在）。
     */
    public DsDataset findByCode(String code) {
        return findByProjectAndCode(code);
    }

    public DsDataset findByProjectAndCode(String code) {
        if (!StringUtils.hasText(code)) {
            return null;
        }
        String normalized = WarehouseTableNaming.normalizeCode(code);
        return datasetMapper.selectOne(new LambdaQueryWrapper<DsDataset>()
                .eq(DsDataset::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(DsDataset::getCode, normalized)
                .last("LIMIT 1"));
    }

    /**
     * 为数仓查询结果的列附加展示名（写入 {@link ColumnSchema#getComment()}，物理名仍在 {@link ColumnSchema#getName()}）。
     */
    public QueryResult applyColumnLabels(Long datasetId, QueryResult qr) {
        if (qr == null) {
            return null;
        }
        List<DsDatasetColumn> defs = listColumns(datasetId);
        if (defs.isEmpty()) {
            return qr;
        }
        Map<String, DsDatasetColumn> byPhysical = new LinkedHashMap<>();
        for (DsDatasetColumn c : defs) {
            if (StringUtils.hasText(c.getColumnName())) {
                byPhysical.put(c.getColumnName().toLowerCase(Locale.ROOT), c);
            }
        }
        List<ColumnSchema> labeled = new ArrayList<>();
        if (qr.getColumns() != null) {
            for (ColumnSchema col : qr.getColumns()) {
                DsDatasetColumn def = byPhysical.get(col.getName().toLowerCase(Locale.ROOT));
                labeled.add(columnWithDisplayLabel(col, def));
            }
        }
        return QueryResult.builder()
                .columns(labeled)
                .rows(qr.getRows())
                .totalRows(qr.getTotalRows())
                .build();
    }

    private static ColumnSchema columnWithDisplayLabel(ColumnSchema col, DsDatasetColumn def) {
        String display = col.getName();
        if (def != null && StringUtils.hasText(def.getColumnAlias())) {
            display = def.getColumnAlias().trim();
        } else if (def != null && StringUtils.hasText(def.getColumnComment())) {
            display = def.getColumnComment().trim();
        }
        return ColumnSchema.builder()
                .name(col.getName())
                .type(col.getType())
                .nullable(col.isNullable())
                .comment(display)
                .build();
    }



    /**
     * 解析数据集对应的数仓表名，优先使用 storageRef。
     *
     * @param dataset 数据集
     * @return 数仓表名
     */
    public String resolveWarehouseTable(DsDataset dataset) {

        if (StringUtils.hasText(dataset.getStorageRef())) {

            SqlIdentifierValidator.validateTableName(dataset.getStorageRef());

            return dataset.getStorageRef();

        }

        Long projectId = dataset.getProjectId() != null ? dataset.getProjectId() : ProjectContextHolder.DEFAULT_PROJECT_ID;
        String projectCode = platformProjectService.requireById(projectId).getCode();
        return WarehouseTableNaming.tableName(projectCode, dataset.getLayer(), dataset.getCode());

    }



    /**
     * 新增或更新数据集及列元数据。
     *
     * @param request 数据集请求
     * @return 保存后的数据集
     */
    @Transactional

    public DsDataset save(DatasetRequest request) {

        String code = WarehouseTableNaming.normalizeCode(request.getCode());

        String layer = WarehouseTableNaming.normalizeLayer(

                request.getLayer() != null ? request.getLayer() : DatasetLayer.ODS.name());

        String storageRef = StringUtils.hasText(request.getStorageRef())

                ? request.getStorageRef()

                : WarehouseTableNaming.tableNameForContext(layer, code);

        SqlIdentifierValidator.validateTableName(storageRef);

        if (StringUtils.hasText(request.getSourceRef())) {

            SqlIdentifierValidator.validateTableName(request.getSourceRef());

        }



        DsDataset entity = new DsDataset();

        entity.setId(request.getId());

        entity.setCode(code);

        entity.setName(request.getName());

        entity.setLayer(layer);

        entity.setDomainId(request.getDomainId());

        entity.setDatasourceId(request.getDatasourceId());

        entity.setSourceRef(request.getSourceRef());

        entity.setStorageType(StorageType.WAREHOUSE_TABLE.name());

        entity.setStorageRef(storageRef);

        entity.setRemark(request.getRemark());

        entity.setProjectId(ProjectContextHolder.requireProjectId());

        entity.setUpdatedAt(LocalDateTime.now());

        if (entity.getId() == null) {
            DsDataset existingByCode = findByProjectAndCode(code);
            if (existingByCode != null) {
                entity.setId(existingByCode.getId());
                entity.setCreatedAt(existingByCode.getCreatedAt());
                if (entity.getRowCount() == null) {
                    entity.setRowCount(existingByCode.getRowCount() != null ? existingByCode.getRowCount() : 0L);
                }
            }
        }

        if (entity.getId() == null) {

            ensureCodeAvailable(code);

            entity.setCreatedAt(LocalDateTime.now());

            entity.setRowCount(0L);

            try {
                datasetMapper.insert(entity);
            } catch (org.springframework.dao.DuplicateKeyException dup) {
                DsDataset raced = findByProjectAndCode(code);
                if (raced == null) {
                    throw dup;
                }
                entity.setId(raced.getId());
                entity.setCreatedAt(raced.getCreatedAt());
                datasetMapper.updateById(entity);
                if (request.getColumns() != null) {
                    columnMapper.delete(new LambdaQueryWrapper<DsDatasetColumn>()
                            .eq(DsDatasetColumn::getDatasetId, entity.getId()));
                }
            }

        } else {

            datasetMapper.updateById(entity);

            if (request.getColumns() != null) {

                columnMapper.delete(new LambdaQueryWrapper<DsDatasetColumn>()

                        .eq(DsDatasetColumn::getDatasetId, entity.getId()));

            }

        }

        if (request.getColumns() != null) {

            saveColumns(entity.getId(), request.getColumns());

            entity.setSchemaJson(toSchemaJson(request.getColumns()));

            datasetMapper.updateById(entity);

        }

        return entity;

    }



    /**
     * 注册 ODS 层数据集，从源表复制数据并创建同步任务。
     *
     * @param request 注册请求
     * @return 注册后的数据集
     */
    @Transactional

    public RegisterOdsResult registerOds(RegisterOdsRequest request) {

        String code = WarehouseTableNaming.normalizeCode(request.getCode());

        ensureCodeAvailable(code);

        SqlIdentifierValidator.validateTableName(request.getSourceTable());

        DataSourceConnector sourceConnector = connectorFactory.create(request.getDatasourceId());

        TableSchema schema = sourceConnector.readSchema(request.getSourceTable());

        String targetTable = WarehouseTableNaming.tableNameForContext(DatasetLayer.ODS.name(), code);

        DatasetRequest dsReq = buildDatasetRequest(code, request, targetTable, schema);

        DsDataset dataset = save(dsReq);

        try {

            long sampleRows = warehouseDatasetService.copySampleFromSource(

                    sourceConnector, request.getSourceTable(), targetTable, ODS_REGISTER_SAMPLE_ROWS);

            dataset.setRowCount(sampleRows);

            datasetMapper.updateById(dataset);

        } catch (Exception e) {

            deleteDatasetMetadata(dataset.getId());

            throw new BizException("register ODS failed: " + e.getMessage());

        }

        DsSyncTask task = new DsSyncTask();

        task.setDatasetId(dataset.getId());

        task.setTriggerType(SyncTriggerType.MANUAL.name());

        task.setEnabled(true);

        task.setCreatedAt(LocalDateTime.now());

        task.setUpdatedAt(LocalDateTime.now());

        syncTaskMapper.insert(task);

        DsSyncLog fullSyncLog = insertRunningSyncLog(dataset.getId());

        datasetSyncWorker.getObject().runFullSync(fullSyncLog.getId(), captureProjectContext());

        return new RegisterOdsResult(dataset, fullSyncLog);

    }



    /**
     * 提交异步全量同步（先做源表字段与数据集字段设计一致性校验）。
     */
    public DsSyncLog startSyncDataset(Long datasetId) {

        DsDataset dataset = getById(datasetId);

        assertNoRunningSync(datasetId);

        if (dataset.getDatasourceId() == null || !StringUtils.hasText(dataset.getSourceRef())) {

            throw new BizException("dataset has no external source to sync");

        }

        assertSourceSupportsDatasetColumns(dataset);

        DsSyncLog log = insertRunningSyncLog(datasetId);

        datasetSyncWorker.getObject().runFullSync(log.getId(), captureProjectContext());

        return log;

    }



    /**
     * 异步任务：执行全量同步并更新日志（由 {@link DatasetSyncWorker} 调用）。
     */
    public void completeFullSync(long syncLogId) {

        DsSyncLog syncLog = syncLogMapper.selectById(syncLogId);

        if (syncLog == null) {

            return;

        }

        if (!"RUNNING".equals(syncLog.getStatus())) {

            return;

        }

        try {

            DsDataset dataset = getById(syncLog.getDatasetId());

            com.wisedata.core.knowledge.SchemaVectorService vectorSvc = schemaVectorService.getIfAvailable();
            com.wisedata.core.knowledge.SchemaVectorService.DatasetSchemaSnapshot schemaBefore =
                    vectorSvc != null ? vectorSvc.captureDatasetSchemaSnapshot(dataset.getId()) : null;

            SqlIdentifierValidator.validateTableName(dataset.getSourceRef());

            DataSourceConnector sourceConnector = connectorFactory.create(dataset.getDatasourceId());

            assertSourceSupportsDatasetColumns(dataset);

            String targetTable = resolveWarehouseTable(dataset);

            long rows = warehouseDatasetService.copyFromSource(

                    sourceConnector, dataset.getSourceRef(), targetTable);

            dataset.setRowCount(rows);

            dataset.setStorageRef(targetTable);

            dataset.setUpdatedAt(LocalDateTime.now());

            datasetMapper.updateById(dataset);

            syncLog.setRowsSynced(rows);

            syncLog.setStatus("SUCCESS");

            final com.wisedata.core.knowledge.SchemaVectorService.DatasetSchemaSnapshot before = schemaBefore;
            schemaVectorService.ifAvailable(s -> s.reindexDatasetIfSchemaChanged(dataset.getId(), before));

        } catch (Exception e) {

            syncLog.setStatus("FAILED");

            syncLog.setErrorMsg(e.getMessage());

            log.warn("full sync failed, datasetId={}, syncLogId={}: {}", syncLog.getDatasetId(), syncLogId, e.getMessage());

        }

        syncLog.setFinishedAt(LocalDateTime.now());

        syncLogMapper.updateById(syncLog);

    }



    /**
     * 最近一条同步日志。
     */
    public DsSyncLog latestSyncLog(Long datasetId) {

        getById(datasetId);

        return syncLogMapper.selectOne(new LambdaQueryWrapper<DsSyncLog>()

                .eq(DsSyncLog::getDatasetId, datasetId)

                .orderByDesc(DsSyncLog::getId)

                .last("LIMIT 1"));

    }



    private DsSyncLog insertRunningSyncLog(Long datasetId) {

        DsSyncLog log = new DsSyncLog();

        log.setDatasetId(datasetId);

        log.setTriggerType(SyncTriggerType.MANUAL.name());

        log.setStartedAt(LocalDateTime.now());

        log.setStatus("RUNNING");

        syncLogMapper.insert(log);

        return log;

    }



    private void assertNoRunningSync(Long datasetId) {

        Long running = syncLogMapper.selectCount(new LambdaQueryWrapper<DsSyncLog>()

                .eq(DsSyncLog::getDatasetId, datasetId)

                .eq(DsSyncLog::getStatus, "RUNNING"));

        if (running != null && running > 0) {

            throw new BizException("已有全量同步进行中，请稍后再试");

        }

    }



    /**
     * 校验数据集「字段设计」中的列在源表中仍存在（源表删字段时需先在字段设计中调整）。
     */
    public void assertSourceSupportsDatasetColumns(DsDataset dataset) {

        List<DsDatasetColumn> defined = listColumns(dataset.getId());

        if (defined.isEmpty()) {

            return;

        }

        DataSourceConnector sourceConnector = connectorFactory.create(dataset.getDatasourceId());

        TableSchema sourceSchema = sourceConnector.readSchema(dataset.getSourceRef());

        Set<String> sourceNames = sourceSchema.getColumns().stream()

                .map(ColumnSchema::getName)

                .filter(StringUtils::hasText)

                .map(name -> name.toLowerCase(Locale.ROOT))

                .collect(Collectors.toCollection(LinkedHashSet::new));

        List<String> missing = defined.stream()

                .map(DsDatasetColumn::getColumnName)

                .filter(StringUtils::hasText)

                .filter(name -> !sourceNames.contains(name.toLowerCase(Locale.ROOT)))

                .toList();

        if (!missing.isEmpty()) {

            throw new BizException("同步失败：源表字段已变更，缺少字段 " + String.join(", ", missing)

                    + "。请在「字段设计」中调整列定义后再同步");

        }

    }



    private ProjectContext captureProjectContext() {

        ProjectContext ctx = ProjectContextHolder.get();

        if (ctx != null) {

            return ctx;

        }

        return new ProjectContext(ProjectContextHolder.requireProjectId(), ProjectContextHolder.requireProjectCode());

    }



    /**
     * 导入 CSV 文件创建数据集，支持指定数据层与备注。
     *
     * @param file   CSV 文件
     * @param code   数据集编码
     * @param name   数据集名称
     * @param layer  数据层
     * @param remark 备注
     * @return 导入后的数据集
     */
    @Transactional

    public ImportFileResult importCsv(MultipartFile file, String code, String name, String layer, String remark) throws Exception {

        validateUploadFile(file, "csv");

        String normalizedCode = WarehouseTableNaming.normalizeCode(code);

        ensureCodeAvailable(normalizedCode);



        List<String[]> allRows = CsvDatasetReader.readAll(file, MAX_IMPORT_ROWS);

        String[] headers = CsvDatasetReader.normalizeHeaders(allRows.getFirst());

        List<Map<String, Object>> rows = readDataRows(headers, allRows);

        String datasetLayer = WarehouseTableNaming.normalizeLayer(

                StringUtils.hasText(layer) ? layer : DatasetLayer.ODS.name());

        return importTabular(normalizedCode, name, datasetLayer, remark, headers, rows);

    }



    /**
     * 导入 CSV 文件创建数据集，默认 ODS 层。
     *
     * @param file CSV 文件
     * @param code 数据集编码
     * @param name 数据集名称
     * @return 导入后的数据集
     */
    @Transactional

    public ImportFileResult importCsv(MultipartFile file, String code, String name) throws Exception {

        return importCsv(file, code, name, DatasetLayer.ODS.name(), null);

    }



    /**
     * 导入 Excel 文件创建数据集，读取首个工作表。
     *
     * @param file Excel 文件
     * @param code 数据集编码
     * @param name 数据集名称
     * @return 导入后的数据集
     */
    @Transactional

    public ImportFileResult importExcel(MultipartFile file, String code, String name) throws Exception {

        validateUploadFile(file, "xlsx");

        String normalizedCode = WarehouseTableNaming.normalizeCode(code);

        ensureCodeAvailable(normalizedCode);

        DataFormatter formatter = new DataFormatter();

        try (Workbook workbook = new XSSFWorkbook(file.getInputStream())) {

            Sheet sheet = workbook.getSheetAt(0);

            Row headerRow = sheet.getRow(0);

            if (headerRow == null) {

                throw new BizException("empty excel file");

            }

            List<String> headers = new ArrayList<>();

            for (Cell cell : headerRow) {

                headers.add(formatter.formatCellValue(cell).trim());

            }

            headers = dedupeHeaders(headers);

            List<Map<String, Object>> rows = new ArrayList<>();

            for (int i = 1; i <= sheet.getLastRowNum() && rows.size() < MAX_IMPORT_ROWS; i++) {

                Row row = sheet.getRow(i);

                if (row == null) {

                    continue;

                }

                Map<String, Object> map = new LinkedHashMap<>();

                for (int j = 0; j < headers.size(); j++) {

                    Cell cell = row.getCell(j);

                    map.put(headers.get(j), cell == null ? null : formatter.formatCellValue(cell));

                }

                rows.add(map);

            }

            return importTabular(normalizedCode, name, DatasetLayer.ODS.name(), null,

                    headers.toArray(new String[0]), rows);

        }

    }



    /**
     * 预览数据集前若干行数据。
     *
     * @param datasetId 数据集 ID
     * @param limit     预览行数上限（1-10000）
     * @return 查询结果
     */
    public QueryResult previewDataset(Long datasetId, int limit) {

        if (limit <= 0 || limit > 10_000) {

            throw new BizException("preview limit must be between 1 and 10000");

        }

        DsDataset dataset = getById(datasetId);

        QueryResult qr = warehouseDatasetService.preview(resolveWarehouseTable(dataset), limit);

        return applyColumnLabels(datasetId, qr);

    }



    /**
     * 分页加载数据集全部数据并合并返回。
     *
     * @param datasetId 数据集 ID
     * @return 完整查询结果
     */
    public QueryResult loadFullDataset(Long datasetId) {

        DsDataset dataset = getById(datasetId);

        String table = resolveWarehouseTable(dataset);

        int pageSize = warehouseConnectorProvider.getBatchSize();

        int offset = 0;

        List<Map<String, Object>> allRows = new ArrayList<>();

        List<ColumnSchema> columns = List.of();

        while (true) {

            QueryResult page = warehouseDatasetService.loadPage(table, pageSize, offset);

            if (offset == 0 && !page.getColumns().isEmpty()) {

                columns = page.getColumns();

            }

            if (page.getRows().isEmpty()) {

                break;

            }

            allRows.addAll(page.getRows());

            offset += pageSize;

        }

        return QueryResult.builder().columns(columns).rows(allRows).totalRows(allRows.size()).build();

    }



    /**
     * 将数据写入数仓并更新数据集元数据与列定义。
     *
     * @param datasetId 数据集 ID
     * @param columns   列 schema
     * @param rows      数据行
     * @return 更新后的数据集
     */
    @Transactional

    public DsDataset writeToWarehouse(Long datasetId, List<ColumnSchema> columns, List<Map<String, Object>> rows) {

        DsDataset dataset = getById(datasetId);

        String tableName = resolveWarehouseTable(dataset);

        long rowCount = warehouseDatasetService.replaceTable(tableName, columns, rows);



        columnMapper.delete(new LambdaQueryWrapper<DsDatasetColumn>().eq(DsDatasetColumn::getDatasetId, datasetId));

        List<DatasetColumnRequest> columnRequests = new ArrayList<>();

        for (int i = 0; i < columns.size(); i++) {

            ColumnSchema column = columns.get(i);

            DatasetColumnRequest col = new DatasetColumnRequest();

            col.setColumnName(column.getName());

            col.setColumnType(column.getType());

            col.setNullableFlag(column.isNullable());

            col.setColumnComment(column.getComment());

            col.setOrdinalPos(i);

            columnRequests.add(col);

        }

        saveColumns(datasetId, columnRequests);



        dataset.setStorageType(StorageType.WAREHOUSE_TABLE.name());

        dataset.setStorageRef(tableName);

        dataset.setRowCount(rowCount);

        dataset.setSchemaJson(toSchemaJson(columnRequests));

        dataset.setUpdatedAt(LocalDateTime.now());

        datasetMapper.updateById(dataset);

        return dataset;

    }



    /**
     * 通用表格数据导入：推断列类型、写入数仓并保存元数据。
     *
     * @param code    数据集编码
     * @param name    数据集名称
     * @param layer   数据层
     * @param remark  备注
     * @param headers 表头
     * @param rows    数据行
     * @return 导入后的数据集
     */
    private ImportFileResult importTabular(String code, String name, String layer, String remark,

                                    String[] headers, List<Map<String, Object>> rows) {

        List<ColumnMapping> mappings = ColumnNameNormalizer.mapAliases(Arrays.asList(headers));

        List<DatasetColumnRequest> columns = new ArrayList<>();

        for (int i = 0; i < mappings.size(); i++) {

            ColumnMapping mapping = mappings.get(i);

            DatasetColumnRequest col = new DatasetColumnRequest();

            col.setColumnAlias(mapping.alias());

            col.setColumnName(mapping.physicalName());

            col.setColumnType(inferColumnType(mapping.alias(), rows));

            col.setOrdinalPos(i);

            columns.add(col);

        }

        String tableName = WarehouseTableNaming.tableNameForContext(layer, code);

        List<ColumnSchema> columnSchemas = columns.stream()

                .map(c -> ColumnSchema.builder()

                        .name(c.getColumnName())

                        .type(c.getColumnType())

                        .nullable(true)

                        .comment(c.getColumnAlias())

                        .build())

                .toList();

        List<Map<String, Object>> physicalRows = remapRows(rows, mappings);



        DatasetRequest request = new DatasetRequest();

        request.setCode(code);

        request.setName(name);

        request.setLayer(layer);

        request.setRemark(remark);

        request.setStorageType(StorageType.WAREHOUSE_TABLE.name());

        request.setStorageRef(tableName);

        request.setColumns(columns);

        DsDataset dataset = save(request);

        List<Map<String, Object>> sampleRows = physicalRows.subList(

                0, Math.min(ODS_REGISTER_SAMPLE_ROWS, physicalRows.size()));

        try {

            warehouseDatasetService.replaceTable(tableName, columnSchemas, sampleRows);

            dataset.setRowCount((long) sampleRows.size());

            dataset.setSchemaJson(toSchemaJson(columns));

            datasetMapper.updateById(dataset);

        } catch (Exception e) {

            deleteDatasetMetadata(dataset.getId());

            log.error("import dataset failed, code={}, table={}, headers={}", code, tableName, Arrays.toString(headers), e);

            throw new BizException("import dataset failed: " + e.getMessage());

        }

        DsSyncLog importLog = insertRunningSyncLog(dataset.getId());

        datasetSyncWorker.getObject().runTabularImport(

                importLog.getId(), captureProjectContext(), dataset.getId(), tableName, columnSchemas,

                new ArrayList<>(physicalRows));

        return new ImportFileResult(dataset, importLog);

    }



    /**
     * 文件导入后台任务：全量写入数仓表。
     */
    public void completeTabularImport(long syncLogId, Long datasetId, String tableName,

                                      List<ColumnSchema> columnSchemas, List<Map<String, Object>> rows) {

        DsSyncLog syncLog = syncLogMapper.selectById(syncLogId);

        if (syncLog == null || !"RUNNING".equals(syncLog.getStatus())) {

            return;

        }

        try {

            DsDataset dataset = getById(datasetId);

            com.wisedata.core.knowledge.SchemaVectorService vectorSvc = schemaVectorService.getIfAvailable();
            com.wisedata.core.knowledge.SchemaVectorService.DatasetSchemaSnapshot schemaBefore =
                    vectorSvc != null ? vectorSvc.captureDatasetSchemaSnapshot(datasetId) : null;

            long rowCount = warehouseDatasetService.replaceTable(tableName, columnSchemas, rows);

            dataset.setRowCount(rowCount);

            dataset.setStorageRef(tableName);

            dataset.setUpdatedAt(LocalDateTime.now());

            datasetMapper.updateById(dataset);

            syncLog.setRowsSynced(rowCount);

            syncLog.setStatus("SUCCESS");

            final com.wisedata.core.knowledge.SchemaVectorService.DatasetSchemaSnapshot before = schemaBefore;
            schemaVectorService.ifAvailable(s -> s.reindexDatasetIfSchemaChanged(datasetId, before));

        } catch (Exception e) {

            syncLog.setStatus("FAILED");

            syncLog.setErrorMsg(e.getMessage());

            log.warn("tabular import async failed, datasetId={}, syncLogId={}: {}", datasetId, syncLogId, e.getMessage());

        }

        syncLog.setFinishedAt(LocalDateTime.now());

        syncLogMapper.updateById(syncLog);

    }



    /**
     * 根据源表 schema 构建数据集保存请求。
     *
     * @param code        数据集编码
     * @param request     注册请求
     * @param targetTable 目标数仓表名
     * @param schema      源表结构
     * @return 数据集请求对象
     */
    private DatasetRequest buildDatasetRequest(String code, RegisterOdsRequest request, String targetTable,

                                               TableSchema schema) {

        DatasetRequest dsReq = new DatasetRequest();

        dsReq.setCode(code);

        dsReq.setName(request.getName());

        dsReq.setLayer(DatasetLayer.ODS.name());

        dsReq.setDatasourceId(request.getDatasourceId());

        dsReq.setSourceRef(request.getSourceTable());

        dsReq.setStorageType(StorageType.WAREHOUSE_TABLE.name());

        dsReq.setStorageRef(targetTable);

        dsReq.setRemark(request.getRemark());

        dsReq.setColumns(schema.getColumns().stream().map(c -> {

            DatasetColumnRequest col = new DatasetColumnRequest();

            col.setColumnName(c.getName());

            col.setColumnType(c.getType());

            col.setNullableFlag(c.isNullable());

            col.setColumnComment(c.getComment());

            return col;

        }).collect(Collectors.toList()));

        return dsReq;

    }



    /**
     * 根据源表 schema 刷新数据集的列元数据与 schema JSON。
     *
     * @param datasetId 数据集 ID
     * @param schema    源表结构
     */
    private void refreshColumnsFromSchema(Long datasetId, TableSchema schema) {

        columnMapper.delete(new LambdaQueryWrapper<DsDatasetColumn>().eq(DsDatasetColumn::getDatasetId, datasetId));

        List<DatasetColumnRequest> columns = new ArrayList<>();

        for (int i = 0; i < schema.getColumns().size(); i++) {

            ColumnSchema column = schema.getColumns().get(i);

            DatasetColumnRequest col = new DatasetColumnRequest();

            col.setColumnName(column.getName());

            col.setColumnType(column.getType());

            col.setNullableFlag(column.isNullable());

            col.setColumnComment(column.getComment());

            col.setOrdinalPos(i);

            columns.add(col);

        }

        saveColumns(datasetId, columns);

        DsDataset dataset = getById(datasetId);

        dataset.setSchemaJson(toSchemaJson(columns));

        datasetMapper.updateById(dataset);

    }



    /**
     * 删除数据集：可选删除数仓物理表，并清理同步记录与 Schema 向量。
     *
     * @param id                数据集 ID
     * @param dropPhysicalTable 是否 DROP 数仓物理表（仅 WAREHOUSE_TABLE）
     */
    @Transactional
    public void delete(Long id, boolean dropPhysicalTable) {
        DsDataset dataset = getById(id);
        schemaVectorService.ifAvailable(s -> s.purgeDataset(id));

        if (dropPhysicalTable
                && StorageType.WAREHOUSE_TABLE.name().equals(dataset.getStorageType())
                && StringUtils.hasText(dataset.getStorageRef())) {
            warehouseDatasetService.dropTableIfExists(dataset.getStorageRef());
        }

        syncLogMapper.delete(new LambdaQueryWrapper<DsSyncLog>().eq(DsSyncLog::getDatasetId, id));
        syncTaskMapper.delete(new LambdaQueryWrapper<DsSyncTask>().eq(DsSyncTask::getDatasetId, id));
        deleteDatasetMetadata(id);
    }

    /**
     * 删除数据集元数据及其列定义。
     *
     * @param datasetId 数据集 ID
     */
    private void deleteDatasetMetadata(Long datasetId) {

        columnMapper.delete(new LambdaQueryWrapper<DsDatasetColumn>().eq(DsDatasetColumn::getDatasetId, datasetId));

        datasetMapper.deleteById(datasetId);

    }



    /**
     * 校验上传文件非空、大小及扩展名。
     *
     * @param file        上传文件
     * @param expectedExt 期望的文件扩展名
     */
    private void validateUploadFile(MultipartFile file, String expectedExt) {

        if (file == null || file.isEmpty()) {

            throw new BizException("upload file is required");

        }

        if (file.getSize() > MAX_UPLOAD_BYTES) {

            throw new BizException("upload file exceeds max size: " + MAX_UPLOAD_BYTES + " bytes");

        }

        String filename = file.getOriginalFilename();

        if (filename == null || !filename.toLowerCase().endsWith("." + expectedExt)) {

            throw new BizException("only ." + expectedExt + " file is supported");

        }

    }



    public void updateRowCount(Long datasetId, long rowCount) {
        DsDataset ds = getById(datasetId);
        ds.setRowCount(rowCount);
        ds.setUpdatedAt(LocalDateTime.now());
        datasetMapper.updateById(ds);
    }

    private void assertProjectAccess(DsDataset ds) {
        long expected = ProjectContextHolder.requireProjectId();
        Long actual = ds.getProjectId();
        if (actual != null && !actual.equals(expected)) {
            throw new BizException("dataset not in current project");
        }
    }

    /**
     * 校验数据集编码未被占用。
     *
     * @param code 数据集编码
     */
    private void ensureCodeAvailable(String code) {

        Long count = datasetMapper.selectCount(new LambdaQueryWrapper<DsDataset>()
                .eq(DsDataset::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(DsDataset::getCode, code));

        if (count != null && count > 0) {

            throw new BizException("dataset code already exists: " + code);

        }

    }



    /**
     * 校验并去重 Excel 表头，冲突时追加数字后缀。
     *
     * @param headers 原始表头
     * @return 去重后的表头
     */
    private List<String> dedupeHeaders(List<String> headers) {

        Set<String> seen = new LinkedHashSet<>();

        List<String> normalized = new ArrayList<>();

        for (String header : headers) {

            if (!StringUtils.hasText(header)) {

                throw new BizException("excel header must not be blank");

            }

            String alias = header.trim();

            String unique = alias;

            int suffix = 1;

            while (!seen.add(unique)) {

                unique = alias + "_" + suffix++;

            }

            normalized.add(unique);

        }

        return normalized;

    }



    /**
     * 根据样本数据推断列的 SQL 类型。
     *
     * @param columnName 列名
     * @param rows       数据行
     * @return SQL 列类型
     */
    private String inferColumnType(String columnName, List<Map<String, Object>> rows) {

        boolean hasValue = false;

        boolean allInteger = true;

        boolean allDecimal = true;

        for (Map<String, Object> row : rows) {

            Object value = row.get(columnName);

            if (isBlankCell(value)) {

                continue;

            }

            hasValue = true;

            String text = String.valueOf(value).trim();

            if (!text.matches("-?\\d+")) {

                allInteger = false;

            }

            try {

                Double.parseDouble(text);

            } catch (NumberFormatException e) {

                allDecimal = false;

            }

        }

        if (!hasValue) {

            return "VARCHAR(512)";

        }

        if (allInteger) {

            return "BIGINT";

        }

        if (allDecimal) {

            return "DOUBLE";

        }

        return "VARCHAR(512)";

    }



    private boolean isBlankCell(Object value) {

        if (value == null) {

            return true;

        }

        if (!(value instanceof String text)) {

            return false;

        }

        String trimmed = text.trim();

        if (trimmed.isEmpty()) {

            return true;

        }

        return switch (trimmed) {

            case "-", "--", "/", "N/A", "n/a", "NA", "na", "NULL", "null", "无" -> true;

            default -> false;

        };

    }



    /**
     * 批量保存数据集列定义。
     *
     * @param datasetId 数据集 ID
     * @param columns   列请求列表
     */
    private void saveColumns(Long datasetId, List<DatasetColumnRequest> columns) {

        int pos = 0;

        for (DatasetColumnRequest col : columns) {

            String physicalName = col.getColumnName();

            if (!StringUtils.hasText(physicalName) && StringUtils.hasText(col.getColumnAlias())) {

                physicalName = ColumnNameNormalizer.toPhysicalName(col.getColumnAlias());

                col.setColumnName(physicalName);

            }

            SqlIdentifierValidator.validateColumnName(physicalName);

            DsDatasetColumn column = new DsDatasetColumn();

            column.setDatasetId(datasetId);

            column.setColumnName(physicalName);

            column.setColumnAlias(col.getColumnAlias());

            column.setColumnType(col.getColumnType());

            column.setNullableFlag(col.getNullableFlag());

            column.setColumnComment(col.getColumnComment());

            column.setOrdinalPos(col.getOrdinalPos() != null ? col.getOrdinalPos() : pos++);

            column.setCreatedAt(LocalDateTime.now());

            columnMapper.insert(column);

        }

    }



    /**
     * 将数据行键从导入列别名映射为物理列名。
     *
     * @param rows     原始数据行（键为列别名）
     * @param mappings 列映射
     * @return 物理列名键的数据行
     */
    private List<Map<String, Object>> remapRows(List<Map<String, Object>> rows, List<ColumnMapping> mappings) {

        List<Map<String, Object>> physicalRows = new ArrayList<>();

        for (Map<String, Object> row : rows) {

            Map<String, Object> physicalRow = new LinkedHashMap<>();

            for (ColumnMapping mapping : mappings) {

                physicalRow.put(mapping.physicalName(), row.get(mapping.alias()));

            }

            physicalRows.add(physicalRow);

        }

        return physicalRows;

    }



    /**
     * 将 CSV 数据行转换为 Map 列表，跳过表头行。
     *
     * @param headers  表头
     * @param allRows  全部 CSV 行
     * @return 数据行列表
     */
    private List<Map<String, Object>> readDataRows(String[] headers, List<String[]> allRows) {

        List<Map<String, Object>> rows = new ArrayList<>();

        for (int i = 1; i < allRows.size(); i++) {

            Map<String, Object> row = new LinkedHashMap<>();

            String[] values = allRows.get(i);

            for (int j = 0; j < headers.length; j++) {

                row.put(headers[j], j < values.length ? values[j] : null);

            }

            rows.add(row);

        }

        return rows;

    }



    /**
     * 将列定义序列化为 JSON 字符串。
     *
     * @param columns 列定义
     * @return JSON 字符串
     */
    private String toSchemaJson(List<DatasetColumnRequest> columns) {

        try {

            return objectMapper.writeValueAsString(columns);

        } catch (JsonProcessingException e) {

            throw new BizException("schema serialize failed");

        }

    }



    /**
     * 替换 DWD 及以上分层的数据集列元数据（不修改 ODS 物理结构）。
     */
    @Transactional
    public List<DsDatasetColumn> replaceColumns(Long datasetId, List<DatasetColumnRequest> columns) {
        projectAuthorizationService.assertPermission(com.wisedata.common.auth.ProjectPermission.WAREHOUSE_ALTER_SCHEMA);
        DsDataset ds = getById(datasetId);
        if (com.wisedata.common.enums.DatasetLayer.ODS.name().equals(ds.getLayer())) {
            throw new BizException("ODS column schema is read-only");
        }
        List<DsDatasetColumn> before = listColumns(datasetId);
        com.wisedata.core.knowledge.SchemaVectorService vectorSvc = schemaVectorService.getIfAvailable();
        com.wisedata.core.knowledge.SchemaVectorService.DatasetSchemaSnapshot schemaBefore =
                vectorSvc != null ? vectorSvc.buildSnapshot(ds, before) : null;
        var beforeNames = before.stream().map(DsDatasetColumn::getColumnName).collect(java.util.stream.Collectors.toSet());
        columnMapper.delete(new LambdaQueryWrapper<DsDatasetColumn>().eq(DsDatasetColumn::getDatasetId, datasetId));
        saveColumns(datasetId, columns);
        String table = resolveWarehouseTable(ds);
        for (DatasetColumnRequest col : columns) {
            if (col.getColumnName() != null && !beforeNames.contains(col.getColumnName())) {
                warehouseSchemaAlterService.ensureColumn(table, col.getColumnName(), col.getColumnType());
            }
        }
        final com.wisedata.core.knowledge.SchemaVectorService.DatasetSchemaSnapshot beforeSnap = schemaBefore;
        schemaVectorService.ifAvailable(s -> s.reindexDatasetIfSchemaChanged(datasetId, beforeSnap));
        return listColumns(datasetId);
    }

}

