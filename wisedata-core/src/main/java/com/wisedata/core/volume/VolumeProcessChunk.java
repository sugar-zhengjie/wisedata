package com.wisedata.core.volume;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class VolumeProcessChunk {
    private String chunkKey;
    private String text;
    private String payloadJson;
    private String artifactType;
}