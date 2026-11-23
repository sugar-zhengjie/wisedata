package com.wisedata.core.volume;

import com.wisedata.core.entity.CatVolumeObject;

import java.nio.file.Path;
import java.util.List;

public interface VolumeProcessor {
    boolean supports(String contentType, String filename);

    List<VolumeProcessChunk> process(Path file, CatVolumeObject object, IngestProcessContext context);
}