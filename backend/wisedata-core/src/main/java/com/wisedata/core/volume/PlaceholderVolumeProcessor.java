package com.wisedata.core.volume;

import com.wisedata.core.entity.CatVolumeObject;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

@Component
@Order(100)
public class PlaceholderVolumeProcessor implements VolumeProcessor {

    @Override
    public boolean supports(String contentType, String filename) {
        return false;
    }

    @Override
    public List<VolumeProcessChunk> process(Path file, CatVolumeObject object, IngestProcessContext context) {
        return Collections.singletonList(VolumeProcessChunk.builder()
                .chunkKey(object.getRelativePath() + "#skipped")
                .text("NOT_IMPLEMENTED: " + object.getRelativePath())
                .artifactType("RAW_INDEX")
                .payloadJson("{\"status\":\"NOT_IMPLEMENTED\"}")
                .build());
    }
}