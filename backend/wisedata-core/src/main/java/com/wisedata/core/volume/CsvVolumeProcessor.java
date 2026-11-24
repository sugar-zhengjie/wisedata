package com.wisedata.core.volume;

import com.wisedata.core.entity.CatVolumeObject;
import com.opencsv.CSVReader;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Component
public class CsvVolumeProcessor implements VolumeProcessor {

    @Override
    public boolean supports(String contentType, String filename) {
        return filename.toLowerCase().endsWith(".csv");
    }

    @Override
    public List<VolumeProcessChunk> process(Path file, CatVolumeObject object, IngestProcessContext context) {
        List<VolumeProcessChunk> chunks = new ArrayList<>();
        try (CSVReader reader = new CSVReader(new InputStreamReader(Files.newInputStream(file), StandardCharsets.UTF_8))) {
            String[] header = reader.readNext();
            StringBuilder batch = new StringBuilder();
            int row = 0;
            String[] line;
            while ((line = reader.readNext()) != null) {
                batch.append(String.join(",", line)).append('\n');
                row++;
                if (row % 200 == 0) {
                    chunks.add(chunk(object, batch.toString(), row));
                    batch.setLength(0);
                }
            }
            if (!batch.isEmpty()) {
                chunks.add(chunk(object, batch.toString(), row));
            }
            if (header != null) {
                chunks.addFirst(VolumeProcessChunk.builder()
                        .chunkKey(object.getRelativePath() + "#header")
                        .text(String.join(",", header))
                        .artifactType("STRUCT_TABLE")
                        .payloadJson("{\"type\":\"csv_header\"}")
                        .build());
            }
        } catch (Exception e) {
            log.warn("csv process failed {}: {}", file, e.getMessage());
            throw new com.wisedata.common.exception.BizException("csv process failed");
        }
        return chunks;
    }

    private VolumeProcessChunk chunk(CatVolumeObject object, String text, int row) {
        return VolumeProcessChunk.builder()
                .chunkKey(object.getRelativePath() + "#rows-" + row)
                .text(text)
                .artifactType("CHUNK")
                .build();
    }
}