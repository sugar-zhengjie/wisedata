package com.wisedata.core.volume;

import com.wisedata.core.entity.CatVolumeObject;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Component
public class WordVolumeProcessor implements VolumeProcessor {

    @Override
    public boolean supports(String contentType, String filename) {
        return filename.toLowerCase().endsWith(".docx");
    }

    @Override
    public List<VolumeProcessChunk> process(Path file, CatVolumeObject object, IngestProcessContext context) {
        List<VolumeProcessChunk> chunks = new ArrayList<>();
        try (InputStream in = Files.newInputStream(file);
             XWPFDocument doc = new XWPFDocument(in)) {
            StringBuilder para = new StringBuilder();
            int idx = 0;
            for (XWPFParagraph p : doc.getParagraphs()) {
                para.append(p.getText()).append('\n');
                if (para.length() > 4000) {
                    chunks.add(VolumeProcessChunk.builder()
                            .chunkKey(object.getRelativePath() + "#p" + idx++)
                            .text(para.toString())
                            .artifactType("CHUNK")
                            .build());
                    para.setLength(0);
                }
            }
            if (!para.isEmpty()) {
                chunks.add(VolumeProcessChunk.builder()
                        .chunkKey(object.getRelativePath() + "#p" + idx)
                        .text(para.toString())
                        .artifactType("CHUNK")
                        .build());
            }
            return chunks;
        } catch (Exception e) {
            throw new com.wisedata.common.exception.BizException("word process failed: " + e.getMessage());
        }
    }
}