package com.dataagent.core.dataset;

import com.dataagent.common.exception.BizException;
import com.opencsv.CSVReader;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * CSV 文件读取与表头规范化工具。
 */
final class CsvDatasetReader {

    /**
     * 私有构造，禁止实例化。
     */
    private CsvDatasetReader() {
    }

    /**
     * 读取 CSV 全部行并校验行数上限。
     *
     * @param file    上传文件
     * @param maxRows 最大数据行数（不含表头）
     * @return 行数组列表，首行为表头
     * @throws Exception 读取异常
     */
    static List<String[]> readAll(MultipartFile file, int maxRows) throws Exception {
        try (BufferedInputStream input = new BufferedInputStream(file.getInputStream())) {
            Charset charset = detectCharset(input);
            try (CSVReader reader = new CSVReader(new InputStreamReader(input, charset))) {
                List<String[]> rows = reader.readAll();
                if (rows.isEmpty()) {
                    throw new BizException("CSV file is empty");
                }
                if (rows.size() - 1 > maxRows) {
                    throw new BizException("CSV row count exceeds limit: " + maxRows);
                }
                return rows;
            }
        }
    }

    /**
     * 规范化表头：去 BOM、去空白、校验非空与唯一性。
     *
     * @param rawHeaders 原始表头数组
     * @return 规范化后的表头
     */
    static String[] normalizeHeaders(String[] rawHeaders) {
        if (rawHeaders == null || rawHeaders.length == 0) {
            throw new BizException("CSV header row is required");
        }
        String[] headers = new String[rawHeaders.length];
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < rawHeaders.length; i++) {
            String header = rawHeaders[i] == null ? "" : rawHeaders[i].trim();
            if (header.startsWith("\uFEFF")) {
                header = header.substring(1).trim();
            }
            if (!StringUtils.hasText(header)) {
                throw new BizException("CSV header column " + (i + 1) + " is blank");
            }
            if (!seen.add(header)) {
                throw new BizException("duplicate CSV header: " + header);
            }
            headers[i] = header;
        }
        return headers;
    }

    /**
     * 检测并跳过 UTF-8 BOM，返回使用的字符集。
     *
     * @param input 缓冲输入流
     * @return 字符集（当前固定 UTF-8）
     * @throws Exception 读取异常
     */
    private static Charset detectCharset(BufferedInputStream input) throws Exception {
        input.mark(3);
        int first = input.read();
        int second = input.read();
        int third = input.read();
        input.reset();
        if (first == 0xEF && second == 0xBB && third == 0xBF) {
            input.read();
            input.read();
            input.read();
        }
        return StandardCharsets.UTF_8;
    }
}
