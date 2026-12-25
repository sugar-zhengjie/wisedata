package com.wisedata.core.warehouse;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.dataset.dto.DatasetColumnRequest;
import com.wisedata.core.dataset.dto.DatasetRequest;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.entity.DwDataDomain;
import com.wisedata.core.mapper.DsDatasetMapper;
import com.wisedata.core.project.ProjectResourceGuard;
import com.wisedata.core.semantic.SemanticDiscoveryService;
import com.wisedata.core.warehouse.dto.OdsToDwdShellBatchRequest;
import com.wisedata.core.warehouse.dto.OdsToDwdShellResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class OdsToDwdShellService {

    private static final String SHELL_REMARK_PREFIX = "DWD_SHELL_FROM_ODS:";

    private final DatasetService datasetService;
    private final DsDatasetMapper datasetMapper;
    private final WarehousePlanningService warehousePlanningService;
    private final LineageRecorder lineageRecorder;
    private final SemanticDiscoveryService semanticDiscoveryService;

    @Transactional
    public OdsToDwdShellResult createShell(Long odsDatasetId, String dwdCodeOverride, Long domainIdOverride) {
        DsDataset ods = requireOds(odsDatasetId);
        String dwdCode = StringUtils.hasText(dwdCodeOverride)
                ? WarehouseTableNaming.normalizeCode(dwdCodeOverride)
                : defaultDwdCode(ods.getCode());
        DsDataset existing = findByCode(dwdCode);
        if (existing != null) {
            return new OdsToDwdShellResult(ods.getId(), ods.getCode(), existing.getId(), existing.getCode(),
                    false, "已存在 DWD 壳数据集");
        }
        Long domainId = domainIdOverride != null ? domainIdOverride : ods.getDomainId();
        DatasetRequest req = new DatasetRequest();
        req.setCode(dwdCode);
        req.setName(ods.getName() + " (DWD)");
        req.setLayer(DatasetLayer.DWD.name());
        req.setDomainId(domainId);
        req.setStorageType(ods.getStorageType());
        req.setStorageRef(ods.getStorageRef());
        req.setDatasourceId(ods.getDatasourceId());
        req.setSourceRef(ods.getSourceRef());
        req.setRemark(SHELL_REMARK_PREFIX + ods.getId());
        req.setColumns(copyColumns(ods.getId()));
        DsDataset dwd = datasetService.save(req);
        if (ods.getRowCount() != null) {
            datasetService.updateRowCount(dwd.getId(), ods.getRowCount());
        }
        lineageRecorder.linkDatasets(ods.getId(), dwd.getId());
        runDiscover(dwd.getId());
        return new OdsToDwdShellResult(ods.getId(), ods.getCode(), dwd.getId(), dwd.getCode(), true,
                "已创建 DWD 逻辑壳（共用物理表），并完成语义发现");
    }

    @Transactional
    public Map<String, Object> createShellsForAllOds(OdsToDwdShellBatchRequest request) {
        if (request == null) {
            request = new OdsToDwdShellBatchRequest();
        }
        DwDataDomain domain = ensureDomain(request.getEnsureDomainCode(), request.getEnsureDomainName());
        List<DsDataset> odsList = datasetMapper.selectList(new LambdaQueryWrapper<DsDataset>()
                .eq(DsDataset::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(DsDataset::getLayer, DatasetLayer.ODS.name())
                .orderByAsc(DsDataset::getCode));
        List<OdsToDwdShellResult> results = new ArrayList<>();
        int odsDomainBackfill = 0;
        for (DsDataset ods : odsList) {
            if (request.isBackfillOdsDomain() && ods.getDomainId() == null && domain.getId() != null) {
                ods.setDomainId(domain.getId());
                datasetMapper.updateById(ods);
                odsDomainBackfill++;
            }
            Long domainId = ods.getDomainId() != null ? ods.getDomainId() : domain.getId();
            results.add(createShell(ods.getId(), null, domainId));
        }
        return Map.of(
                "domain", domain,
                "odsDomainBackfill", odsDomainBackfill,
                "results", results);
    }

    public DwDataDomain ensureDomain(String code, String name) {
        String c = StringUtils.hasText(code) ? code.trim() : "clinical";
        String n = StringUtils.hasText(name) ? name.trim() : "临床试验";
        List<DwDataDomain> list = warehousePlanningService.listDomains();
        for (DwDataDomain d : list) {
            if (c.equalsIgnoreCase(d.getCode())) {
                return d;
            }
        }
        DwDataDomain row = new DwDataDomain();
        row.setCode(c);
        row.setName(n);
        row.setDescription("演示/临床 ODS→DWD 自动 Ensured");
        return warehousePlanningService.saveDomain(row);
    }

    private void runDiscover(Long dwdDatasetId) {
        try {
            semanticDiscoveryService.discoverFromDataset(dwdDatasetId, "ods-dwd-shell");
        } catch (Exception ignored) {
            // discovery optional
        }
    }

    private List<DatasetColumnRequest> copyColumns(Long odsId) {
        List<DatasetColumnRequest> out = new ArrayList<>();
        for (DsDatasetColumn col : datasetService.listColumns(odsId)) {
            DatasetColumnRequest c = new DatasetColumnRequest();
            c.setColumnName(col.getColumnName());
            c.setColumnAlias(col.getColumnAlias());
            c.setColumnType(col.getColumnType());
            c.setNullableFlag(col.getNullableFlag());
            c.setColumnComment(col.getColumnComment());
            c.setOrdinalPos(col.getOrdinalPos());
            out.add(c);
        }
        return out;
    }

    private DsDataset requireOds(Long id) {
        DsDataset ds = datasetService.getById(id);
        if (ds == null || !DatasetLayer.ODS.name().equalsIgnoreCase(ds.getLayer())) {
            throw new BizException("仅支持 ODS 数据集创建 DWD 壳");
        }
        ProjectResourceGuard.assertSameProject(ds.getProjectId(), "数据集");
        return ds;
    }

    private DsDataset findByCode(String code) {
        return datasetMapper.selectOne(new LambdaQueryWrapper<DsDataset>()
                .eq(DsDataset::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(DsDataset::getCode, code)
                .last("LIMIT 1"));
    }

    static String defaultDwdCode(String odsCode) {
        String base = odsCode == null ? "ods" : odsCode.trim().toLowerCase(Locale.ROOT);
        if (base.endsWith("_dwd")) {
            return base;
        }
        return base + "_dwd";
    }
}