package com.wisedata.core.volume;

import com.wisedata.core.entity.CatVolumeObject;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JsonVolumeProcessor implements VolumeProcessor {

    private final ObjectMapper objectMapper;

    @Override
    public boolean supports(String contentType, String filename) {
        return filename.toLowerCase().endsWith(".json");
    }

    @Override
    public List<VolumeProcessChunk> process(Path file, CatVolumeObject object, IngestProcessContext context) {
        try {
            String raw = Files.readString(file);
            JsonNode node = objectMapper.readTree(raw);
            List<VolumeProcessChunk> chunks = new ArrayList<>();
            if (node.isArray()) {
                int i = 0;
                for (JsonNode item : node) {
                    chunks.add(VolumeProcessChunk.builder()
                            .chunkKey(object.getRelativePath() + "#" + i++)
                            .text(item.toString())
                            .artifactType("CHUNK")
                            .build());
                }
            } else {
                chunks.add(VolumeProcessChunk.builder()
                        .chunkKey(object.getRelativePath() + "#0")
                        .text(raw.length() > 8000 ? raw.substring(0, 8000) : raw)
                        .artifactType("CHUNK")
                        .build());
            }
            return chunks;
        } catch (Exception e) {
            throw new com.wisedata.common.exception.BizException("json process failed: " + e.getMessage());
        }
    }
}