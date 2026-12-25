package com.wisedata.core.catalog;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.project.ProjectResourceGuard;
import com.wisedata.core.catalog.dto.VolumeRequest;
import com.wisedata.core.entity.CatVolume;
import com.wisedata.core.entity.CatVolumeObject;
import com.wisedata.core.mapper.CatVolumeMapper;
import com.wisedata.core.mapper.CatVolumeObjectMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class VolumeCatalogService {

    private final CatVolumeMapper volumeMapper;
    private final CatVolumeObjectMapper objectMapper;

    public List<CatVolume> listVolumes() {
        return volumeMapper.selectList(new LambdaQueryWrapper<CatVolume>()
                .eq(CatVolume::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(CatVolume::getId));
    }

    public PageResult<CatVolume> pageVolumes(PageQuery query) {
        return MapperPage.select(volumeMapper, new LambdaQueryWrapper<CatVolume>()
                .eq(CatVolume::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(CatVolume::getId), query);
    }

    public CatVolume save(VolumeRequest request) {
        CatVolume vol = new CatVolume();
        vol.setId(request.getId());
        vol.setCode(request.getCode());
        vol.setName(request.getName());
        vol.setVolumeType(request.getVolumeType() != null ? request.getVolumeType() : "FILE_SET");
        vol.setStorageUri(request.getStorageUri());
        vol.setRemark(request.getRemark());
        vol.setEnabled(true);
        vol.setUpdatedAt(LocalDateTime.now());
        long projectId = ProjectContextHolder.requireProjectId();
        vol.setProjectId(projectId);
        if (vol.getId() == null) {
            vol.setCreatedAt(LocalDateTime.now());
            volumeMapper.insert(vol);
        } else {
            require(vol.getId());
            volumeMapper.updateById(vol);
        }
        return vol;
    }

    public CatVolume require(Long id) {
        CatVolume vol = volumeMapper.selectById(id);
        if (vol == null) {
            throw new BizException("volume not found");
        }
        ProjectResourceGuard.assertSameProject(vol.getProjectId(), "数据卷");
        return vol;
    }

    public int scanVolumeObjects(Long volumeId) {
        CatVolume vol = require(volumeId);
        Path root = Path.of(vol.getStorageUri());
        if (!Files.isDirectory(root)) {
            throw new BizException("storage path is not a directory: " + vol.getStorageUri());
        }
        objectMapper.delete(new LambdaQueryWrapper<CatVolumeObject>().eq(CatVolumeObject::getVolumeId, volumeId));
        int count = 0;
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : walk.filter(Files::isRegularFile).toList()) {
                CatVolumeObject obj = new CatVolumeObject();
                obj.setVolumeId(volumeId);
                obj.setRelativePath(root.relativize(p).toString().replace('\\', '/'));
                try {
                    obj.setSizeBytes(Files.size(p));
                    obj.setMtime(LocalDateTime.ofInstant(Files.getLastModifiedTime(p).toInstant(), ZoneId.systemDefault()));
                } catch (IOException ignored) {
                }
                obj.setContentType(guessContentType(p.getFileName().toString()));
                obj.setCreatedAt(LocalDateTime.now());
                objectMapper.insert(obj);
                count++;
            }
        } catch (IOException e) {
            throw new BizException("scan failed: " + e.getMessage());
        }
        return count;
    }

    public List<CatVolumeObject> listObjects(Long volumeId) {
        return objectMapper.selectList(new LambdaQueryWrapper<CatVolumeObject>()
                .eq(CatVolumeObject::getVolumeId, volumeId)
                .orderByAsc(CatVolumeObject::getId));
    }

    public PageResult<CatVolumeObject> pageObjects(Long volumeId, PageQuery query) {
        require(volumeId);
        return MapperPage.select(objectMapper, new LambdaQueryWrapper<CatVolumeObject>()
                .eq(CatVolumeObject::getVolumeId, volumeId)
                .orderByAsc(CatVolumeObject::getId), query);
    }

    private String guessContentType(String filename) {
        String lower = filename.toLowerCase();
        if (lower.endsWith(".csv")) return "text/csv";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".xlsx") || lower.endsWith(".xls")) return "application/vnd.ms-excel";
        if (lower.endsWith(".docx") || lower.endsWith(".doc")) return "application/msword";
        return "application/octet-stream";
    }
}