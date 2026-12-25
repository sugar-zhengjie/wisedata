package com.wisedata.core.analytics;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.core.analytics.dto.AnalyticsProvenance;
import com.wisedata.core.entity.BizKnowledgeTerm;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.BizKnowledgeTermMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class TermResolutionService {

    private final BizKnowledgeTermMapper termMapper;
    private final SemMetricMapper metricMapper;

    public List<AnalyticsProvenance.TermHit> resolve(String question) {
        if (!StringUtils.hasText(question)) {
            return List.of();
        }
        long projectId = ProjectContextHolder.requireProjectId();
        String text = question.trim().toLowerCase(Locale.ROOT);
        List<BizKnowledgeTerm> terms = termMapper.selectList(new LambdaQueryWrapper<BizKnowledgeTerm>()
                .eq(BizKnowledgeTerm::getProjectId, projectId)
                .eq(BizKnowledgeTerm::getEnabled, true)
                .orderByDesc(BizKnowledgeTerm::getPriority)
                .orderByAsc(BizKnowledgeTerm::getId));
        List<AnalyticsProvenance.TermHit> hits = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>();
        for (BizKnowledgeTerm t : terms) {
            if (matches(text, t) && seen.add(t.getId())) {
                hits.add(toHit(t));
            }
        }
        return hits;
    }

    private boolean matches(String text, BizKnowledgeTerm t) {
        if (containsToken(text, t.getTerm())) {
            return true;
        }
        if (StringUtils.hasText(t.getSynonyms())) {
            for (String syn : t.getSynonyms().split("[,，;；]")) {
                if (containsToken(text, syn.trim())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean containsToken(String text, String token) {
        if (!StringUtils.hasText(token)) {
            return false;
        }
        String t = token.trim().toLowerCase(Locale.ROOT);
        return text.contains(t);
    }

    private AnalyticsProvenance.TermHit toHit(BizKnowledgeTerm t) {
        AnalyticsProvenance.TermHit hit = new AnalyticsProvenance.TermHit();
        hit.setTermId(t.getId());
        hit.setTerm(t.getTerm());
        String type = t.getTargetType() == null ? "COLUMN" : t.getTargetType().toUpperCase(Locale.ROOT);
        hit.setTargetType(type);
        hit.setMetricCode(t.getMetricCode());
        hit.setColumnName(t.getColumnName());
        hit.setDatasetId(t.getDatasetId());
        return hit;
    }

    public void validateTermBinding(BizKnowledgeTerm term) {
        String type = term.getTargetType() == null ? "COLUMN" : term.getTargetType().toUpperCase(Locale.ROOT);
        if ("METRIC".equals(type)) {
            if (!StringUtils.hasText(term.getMetricCode())) {
                throw new com.wisedata.common.exception.BizException("METRIC 类型术语需填写 metric_code");
            }
            SemMetric m = metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                    .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                    .eq(SemMetric::getCode, term.getMetricCode())
                    .eq(SemMetric::getStatus, SemanticStatus.PUBLISHED.name()));
            if (m == null) {
                throw new com.wisedata.common.exception.BizException("metric_code 必须是已发布指标");
            }
        }
    }
}