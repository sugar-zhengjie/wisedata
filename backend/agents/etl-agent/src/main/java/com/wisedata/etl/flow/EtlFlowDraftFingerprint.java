package com.wisedata.etl.flow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.etl.flow.dto.EtlFlowDraftSpec;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

/** 草案构图逻辑指纹（不含 flowName / session，用于对齐两路输入是否一致）。 */
public final class EtlFlowDraftFingerprint {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private EtlFlowDraftFingerprint() {
    }

    public static String of(EtlFlowDraftSpec spec, List<Long> effectiveDatasetIds) {
        try {
            String planJson = spec.getPlan() != null ? MAPPER.writeValueAsString(spec.getPlan()) : "{}";
            String ds = effectiveDatasetIds == null ? "" : effectiveDatasetIds.stream()
                    .map(String::valueOf)
                    .collect(Collectors.joining(","));
            String msg = spec.getUserMessage() != null ? spec.getUserMessage().trim() : "";
            String rag = spec.getRagSearchQuery() != null ? spec.getRagSearchQuery().trim() : "";
            String raw = "msg=" + msg + "|rag=" + rag + "|plan=" + planJson + "|datasets=" + ds;
            return DigestUtils.md5DigestAsHex(raw.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return "err";
        }
    }
}