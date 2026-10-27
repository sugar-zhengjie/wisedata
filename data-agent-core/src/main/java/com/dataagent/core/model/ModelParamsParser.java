package com.dataagent.core.model;

import com.dataagent.common.exception.BizException;
import com.dataagent.core.model.dto.ModelExtraParams;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Map;

/**
 * 模型扩展参数 JSON 解析与合并工具。
 */
@Component
@RequiredArgsConstructor
public class ModelParamsParser {

    private final ObjectMapper objectMapper;

    /**
     * 将 JSON 字符串解析为扩展参数对象。
     *
     * @param extraParamsJson JSON 字符串，空则返回默认对象
     * @return 扩展参数
     */
    public ModelExtraParams parse(String extraParamsJson) {
        if (!StringUtils.hasText(extraParamsJson)) {
            return new ModelExtraParams();
        }
        try {
            return objectMapper.readValue(extraParamsJson, ModelExtraParams.class);
        } catch (JsonProcessingException e) {
            throw new BizException("invalid model extraParams json: " + e.getMessage());
        }
    }

    /**
     * 将扩展参数对象序列化为 JSON。
     *
     * @param params 扩展参数，null 返回 null
     * @return JSON 字符串
     */
    public String serialize(ModelExtraParams params) {
        if (params == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(params);
        } catch (JsonProcessingException e) {
            throw new BizException("model extraParams serialize failed");
        }
    }

    /**
     * 将 Map 形式的扩展参数序列化为 JSON。
     *
     * @param params 参数 Map，空则返回 null
     * @return JSON 字符串
     */
    public String serialize(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(params);
        } catch (JsonProcessingException e) {
            throw new BizException("model extraParams serialize failed");
        }
    }

    /**
     * 将 patch 合并到已有 JSON 并重新序列化。
     *
     * @param existingJson 已有 JSON，可为 null
     * @param patch        待合并的键值对
     * @return 合并后的 JSON 字符串
     */
    public String merge(String existingJson, Map<String, Object> patch) {
        if (patch == null || patch.isEmpty()) {
            return existingJson;
        }
        try {
            ModelExtraParams merged = parse(existingJson);
            @SuppressWarnings("unchecked")
            Map<String, Object> mergedMap = objectMapper.convertValue(merged, Map.class);
            mergedMap.putAll(patch);
            return objectMapper.writeValueAsString(mergedMap);
        } catch (JsonProcessingException e) {
            throw new BizException("model extraParams merge failed");
        }
    }
}
