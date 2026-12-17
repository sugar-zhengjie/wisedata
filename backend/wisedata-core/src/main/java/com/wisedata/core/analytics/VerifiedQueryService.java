package com.wisedata.core.analytics;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.entity.BiVerifiedQuery;
import com.wisedata.core.mapper.BiVerifiedQueryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class VerifiedQueryService {

    private final BiVerifiedQueryMapper verifiedQueryMapper;
    private final ObjectMapper objectMapper;

    public List<AnalyticsSlotFiller.VerifiedHint> hints() {
        List<BiVerifiedQuery> rows = verifiedQueryMapper.selectList(new LambdaQueryWrapper<BiVerifiedQuery>()
                .eq(BiVerifiedQuery::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(BiVerifiedQuery::getId)
                .last("LIMIT 100"));
        List<AnalyticsSlotFiller.VerifiedHint> hints = new ArrayList<>();
        for (BiVerifiedQuery row : rows) {
            hints.add(new AnalyticsSlotFiller.VerifiedHint(row.getQuestion(), read(row.getQueryJson())));
        }
        return hints;
    }

    public BiVerifiedQuery save(String question, AnalyticsQuery query) {
        if (question == null || question.isBlank() || query == null || query.getMetricCode() == null) {
            throw new BizException("verified query requires a question and a metric");
        }
        try {
            BiVerifiedQuery row = new BiVerifiedQuery();
            row.setProjectId(ProjectContextHolder.requireProjectId());
            row.setQuestion(question.trim());
            row.setQueryJson(objectMapper.writeValueAsString(query));
            row.setCreatedAt(LocalDateTime.now());
            verifiedQueryMapper.insert(row);
            return row;
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BizException("failed to save verified query");
        }
    }

    private AnalyticsQuery read(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, AnalyticsQuery.class);
        } catch (Exception ex) {
            return null;
        }
    }
}
