package com.wisedata.core.volume;

import com.wisedata.core.entity.CatVolumeObject;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Component
public class ExcelVolumeProcessor implements VolumeProcessor {

    @Override
    public boolean supports(String contentType, String filename) {
        String f = filename.toLowerCase();
        return f.endsWith(".xlsx") || f.endsWith(".xls");
    }

    @Override
    public List<VolumeProcessChunk> process(Path file, CatVolumeObject object, IngestProcessContext context) {
        List<VolumeProcessChunk> chunks = new ArrayList<>();
        try (InputStream in = Files.newInputStream(file);
             Workbook wb = file.toString().toLowerCase().endsWith(".xls")
                     ? new HSSFWorkbook(in) : new XSSFWorkbook(in)) {
            for (int s = 0; s < wb.getNumberOfSheets(); s++) {
                Sheet sheet = wb.getSheetAt(s);
                StringBuilder rows = new StringBuilder();
                int rowNum = 0;
                for (Row row : sheet) {
                    for (Cell cell : row) {
                        rows.append(cellToString(cell)).append('\t');
                    }
                    rows.append('\n');
                    rowNum++;
                    if (rowNum % 100 == 0) {
                        chunks.add(VolumeProcessChunk.builder()
                                .chunkKey(object.getRelativePath() + "#sheet" + s + "-r" + rowNum)
                                .text(rows.toString())
                                .artifactType("CHUNK")
                                .build());
                        rows.setLength(0);
                    }
                }
                if (!rows.isEmpty()) {
                    chunks.add(VolumeProcessChunk.builder()
                            .chunkKey(object.getRelativePath() + "#sheet" + s + "-end")
                            .text(rows.toString())
                            .artifactType("STRUCT_TABLE")
                            .payloadJson("{\"sheetIndex\":" + s + "}")
                            .build());
                }
            }
            return chunks;
        } catch (Exception e) {
            throw new com.wisedata.common.exception.BizException("excel process failed: " + e.getMessage());
        }
    }

    private String cellToString(Cell cell) {
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> DateUtil.isCellDateFormatted(cell)
                    ? cell.getLocalDateTimeCellValue().toString()
                    : String.valueOf(cell.getNumericCellValue());
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            default -> "";
        };
    }
}