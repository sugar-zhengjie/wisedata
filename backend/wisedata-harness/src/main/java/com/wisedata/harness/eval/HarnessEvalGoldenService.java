package com.wisedata.harness.eval;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.entity.BiVerifiedQuery;
import com.wisedata.core.mapper.BiVerifiedQueryMapper;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.project.ProjectResourceGuard;
import com.wisedata.harness.persistence.HarnessEvalGolden;
import com.wisedata.harness.persistence.HarnessEvalGoldenMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class HarnessEvalGoldenService {

    private static final Set<String> MODES = Set.of("REPLY", "DSL", "DSL_SQL");

    private final HarnessEvalGoldenMapper goldenMapper;
    private final BiVerifiedQueryMapper verifiedQueryMapper;
    private final ObjectMapper objectMapper;

    public List<HarnessEvalGolden> list() {
        return goldenMapper.selectList(new LambdaQueryWrapper<HarnessEvalGolden>()
                .eq(HarnessEvalGolden::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(HarnessEvalGolden::getId));
    }

    public PageResult<HarnessEvalGolden> page(PageQuery query) {
        return MapperPage.select(goldenMapper, new LambdaQueryWrapper<HarnessEvalGolden>()
                .eq(HarnessEvalGolden::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(HarnessEvalGolden::getId), query);
    }

    public HarnessEvalGolden save(HarnessEvalGolden input) {
        long projectId = ProjectContextHolder.requireProjectId();
        if (input.getId() != null) {
            HarnessEvalGolden existing = goldenMapper.selectById(input.getId());
            if (existing != null) {
                ProjectResourceGuard.assertSameProject(existing.getProjectId(), "评测用例");
            }
        }
        input.setProjectId(projectId);
        if (!StringUtils.hasText(input.getCaseCode())) {
            throw new BizException("case_code 不能为空");
        }
        if (!StringUtils.hasText(input.getAgentType())) {
            input.setAgentType("ANALYTICS");
        }
        String mode = input.getEvalMode() == null ? "REPLY" : input.getEvalMode().toUpperCase(Locale.ROOT);
        if (!MODES.contains(mode)) {
            throw new BizException("eval_mode 须为 REPLY、DSL 或 DSL_SQL");
        }
        input.setEvalMode(mode);
        if (input.getEnabled() == null) {
            input.setEnabled(true);
        }
        if (input.getMinSimilarity() == null) {
            input.setMinSimilarity(0.75);
        }
        if ("DSL".equals(mode) || "DSL_SQL".equals(mode)) {
            if (!StringUtils.hasText(input.getExpectedDslJson())) {
                throw new BizException("DSL 模式须填写 expected_dsl_json");
            }
            validateJson(input.getExpectedDslJson());
        } else if (!StringUtils.hasText(input.getExpectedReply())) {
            throw new BizException("REPLY 模式须填写 expected_reply");
        }
        if (input.getCreatedAt() == null && input.getId() == null) {
            input.setCreatedAt(LocalDateTime.now());
        }
        if (input.getId() == null) {
            goldenMapper.insert(input);
        } else {
            goldenMapper.updateById(input);
        }
        return input;
    }

    public HarnessEvalGolden createFromVerified(Long verifiedId) {
        BiVerifiedQuery verified = verifiedQueryMapper.selectById(verifiedId);
        if (verified == null) {
            throw new BizException("verified query not found");
        }
        ProjectResourceGuard.assertSameProject(verified.getProjectId(), "可信问数");
        AnalyticsQuery query;
        try {
            query = objectMapper.readValue(verified.getQueryJson(), AnalyticsQuery.class);
        } catch (Exception ex) {
            throw new BizException("verified query_json 无效");
        }
        if (query == null || !StringUtils.hasText(query.getMetricCode())) {
            throw new BizException("verified 记录缺少 metricCode");
        }
        Map<String, Object> expected = new LinkedHashMap<>();
        expected.put("metricCode", query.getMetricCode());
        if (query.getComparison() != null) {
            expected.put("comparison", query.getComparison());
        }
        if (query.getDimensions() != null && !query.getDimensions().isEmpty()) {
            expected.put("dimensions", query.getDimensions());
        }
        String expectedJson;
        try {
            expectedJson = objectMapper.writeValueAsString(expected);
        } catch (Exception ex) {
            throw new BizException("无法序列化 expected DSL");
        }
        HarnessEvalGolden golden = new HarnessEvalGolden();
        golden.setCaseCode("verified_" + verifiedId);
        golden.setAgentType("ANALYTICS");
        golden.setUserPrompt(verified.getQuestion());
        golden.setEvalMode("DSL");
        golden.setExpectedDslJson(expectedJson);
        golden.setExpectedReply("");
        golden.setEnabled(true);
        golden.setMinSimilarity(0.75);
        return save(golden);
    }

    /** 飞轮：从高命中 verified 键与问数 DSL 快照晋升 Golden（无需 bi_verified_query 行）。 */
    public HarnessEvalGolden createFromVerifiedPayload(String verifiedKey, String dslJson) {
        AnalyticsQuery query;
        try {
            query = objectMapper.readValue(dslJson, AnalyticsQuery.class);
        } catch (Exception ex) {
            throw new BizException("DSL 快照无效");
        }
        if (query == null || !StringUtils.hasText(query.getMetricCode())) {
            throw new BizException("DSL 缺少 metricCode");
        }
        Map<String, Object> expected = new LinkedHashMap<>();
        expected.put("metricCode", query.getMetricCode());
        if (query.getComparison() != null) {
            expected.put("comparison", query.getComparison());
        }
        if (query.getDimensions() != null && !query.getDimensions().isEmpty()) {
            expected.put("dimensions", query.getDimensions());
        }
        String expectedJson;
        try {
            expectedJson = objectMapper.writeValueAsString(expected);
        } catch (Exception ex) {
            throw new BizException("无法序列化 expected DSL");
        }
        String code = "verified_" + verifiedKey.replaceAll("[^a-zA-Z0-9_-]", "_");
        HarnessEvalGolden existing = goldenMapper.selectOne(new LambdaQueryWrapper<HarnessEvalGolden>()
                .eq(HarnessEvalGolden::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(HarnessEvalGolden::getCaseCode, code)
                .last("LIMIT 1"));
        if (existing != null) {
            return existing;
        }
        HarnessEvalGolden golden = new HarnessEvalGolden();
        golden.setCaseCode(code);
        golden.setAgentType("ANALYTICS");
        golden.setUserPrompt("verified:" + verifiedKey);
        golden.setEvalMode("DSL");
        golden.setExpectedDslJson(expectedJson);
        golden.setExpectedReply("");
        golden.setEnabled(true);
        golden.setMinSimilarity(0.75);
        return save(golden);
    }

    public void delete(Long id) {
        HarnessEvalGolden existing = goldenMapper.selectById(id);
        if (existing != null) {
            ProjectResourceGuard.assertSameProject(existing.getProjectId(), "评测用例");
        }
        goldenMapper.deleteById(id);
    }

    private void validateJson(String json) {
        try {
            objectMapper.readTree(json);
        } catch (Exception ex) {
            throw new BizException("expected_dsl_json 不是合法 JSON：" + ex.getMessage());
        }
    }
}