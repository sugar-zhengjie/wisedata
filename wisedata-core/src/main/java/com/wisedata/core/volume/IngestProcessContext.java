package com.wisedata.core.volume;

import lombok.Builder;
import lombok.Data;

import java.nio.file.Path;

@Data
@Builder
public class IngestProcessContext {
    private Long volumeId;
    private Long ingestJobId;
    private Path volumeRoot;
}