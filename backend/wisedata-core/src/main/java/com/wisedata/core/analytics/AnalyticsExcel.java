package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.ChartSpec;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class AnalyticsExcel {

    private AnalyticsExcel() {
    }

    public static byte[] write(ChartSpec chart) {
        List<Map<String, Object>> rows = chart == null || chart.getData() == null ? List.of() : chart.getData();
        List<String> headers = new ArrayList<>();
        if (!rows.isEmpty()) {
            headers.addAll(rows.getFirst().keySet());
        }
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("data");
            Row header = sheet.createRow(0);
            for (int i = 0; i < headers.size(); i++) {
                header.createCell(i).setCellValue(headers.get(i));
            }
            for (int r = 0; r < rows.size(); r++) {
                Row excelRow = sheet.createRow(r + 1);
                Map<String, Object> row = rows.get(r);
                for (int c = 0; c < headers.size(); c++) {
                    Object value = row.get(headers.get(c));
                    if (value instanceof Number number) {
                        excelRow.createCell(c).setCellValue(number.doubleValue());
                    } else {
                        excelRow.createCell(c).setCellValue(value == null ? "" : String.valueOf(value));
                    }
                }
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new com.wisedata.common.exception.BizException("excel export failed");
        }
    }
}
