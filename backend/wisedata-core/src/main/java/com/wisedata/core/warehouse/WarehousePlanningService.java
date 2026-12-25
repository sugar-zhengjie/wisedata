package com.wisedata.core.warehouse;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DwBusinessProcess;
import com.wisedata.core.entity.DwDataDomain;
import com.wisedata.core.mapper.DsDatasetMapper;
import com.wisedata.core.mapper.DwBusinessProcessMapper;
import com.wisedata.core.mapper.DwDataDomainMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WarehousePlanningService {

    private static final List<String> LAYERS = List.of("ODS", "DWD", "DWS", "DIM", "ADS");

    private final DwDataDomainMapper domainMapper;
    private final DwBusinessProcessMapper processMapper;
    private final DsDatasetMapper datasetMapper;

    public List<DwDataDomain> listDomains() {
        return domainMapper.selectList(new LambdaQueryWrapper<DwDataDomain>()
                .eq(DwDataDomain::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByAsc(DwDataDomain::getCode));
    }

    public PageResult<DwDataDomain> pageDomains(PageQuery query) {
        return MapperPage.select(domainMapper, new LambdaQueryWrapper<DwDataDomain>()
                .eq(DwDataDomain::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByAsc(DwDataDomain::getCode), query);
    }

    public DwDataDomain saveDomain(DwDataDomain row) {
        row.setProjectId(ProjectContextHolder.requireProjectId());
        if (row.getId() == null) {
            row.setCreatedAt(LocalDateTime.now());
            domainMapper.insert(row);
        } else {
            domainMapper.updateById(row);
        }
        return row;
    }

    public void deleteDomain(Long id) {
        domainMapper.deleteById(id);
    }

    public List<DwBusinessProcess> listProcesses(Long domainId) {
        var q = new LambdaQueryWrapper<DwBusinessProcess>()
                .eq(DwBusinessProcess::getProjectId, ProjectContextHolder.requireProjectId());
        if (domainId != null) {
            q.eq(DwBusinessProcess::getDomainId, domainId);
        }
        return processMapper.selectList(q.orderByAsc(DwBusinessProcess::getCode));
    }

    public PageResult<DwBusinessProcess> pageProcesses(Long domainId, PageQuery query) {
        var q = new LambdaQueryWrapper<DwBusinessProcess>()
                .eq(DwBusinessProcess::getProjectId, ProjectContextHolder.requireProjectId());
        if (domainId != null) {
            q.eq(DwBusinessProcess::getDomainId, domainId);
        }
        return MapperPage.select(processMapper, q.orderByAsc(DwBusinessProcess::getCode), query);
    }

    public DwBusinessProcess saveProcess(DwBusinessProcess row) {
        row.setProjectId(ProjectContextHolder.requireProjectId());
        if (row.getId() == null) {
            row.setCreatedAt(LocalDateTime.now());
            processMapper.insert(row);
        } else {
            processMapper.updateById(row);
        }
        return row;
    }

    public void deleteProcess(Long id) {
        processMapper.deleteById(id);
    }

    public Map<String, Object> planningMatrix() {
        long projectId = ProjectContextHolder.requireProjectId();
        List<DwDataDomain> domains = listDomains();
        if (domains.isEmpty()) {
            DwDataDomain general = new DwDataDomain();
            general.setCode("default");
            general.setName("默认域");
            domains = List.of(general);
        }
        List<DsDataset> datasets = datasetMapper.selectList(new LambdaQueryWrapper<DsDataset>()
                .eq(DsDataset::getProjectId, projectId));
        Map<Long, Set<String>> layersByDomain = datasets.stream()
                .filter(d -> d.getDomainId() != null && d.getLayer() != null)
                .collect(Collectors.groupingBy(DsDataset::getDomainId,
                        Collectors.mapping(d -> d.getLayer().toUpperCase(Locale.ROOT), Collectors.toSet())));

        List<Map<String, Object>> rows = new ArrayList<>();
        List<String> gaps = new ArrayList<>();
        for (DwDataDomain domain : domains) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("domainId", domain.getId());
            row.put("domainCode", domain.getCode());
            row.put("domainName", domain.getName());
            Set<String> present = domain.getId() == null ? Set.of() : layersByDomain.getOrDefault(domain.getId(), Set.of());
            Map<String, Boolean> layerPresence = new LinkedHashMap<>();
            for (String layer : LAYERS) {
                boolean has = present.contains(layer);
                layerPresence.put(layer, has);
                if (!has && ("DWD".equals(layer) || "DWS".equals(layer))) {
                    gaps.add(domain.getCode() + " 缺少 " + layer);
                }
            }
            row.put("layers", layerPresence);
            rows.add(row);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("layers", LAYERS);
        result.put("rows", rows);
        result.put("gaps", gaps);
        return result;
    }
}