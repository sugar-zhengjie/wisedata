package com.wisedata.core.quality;

import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.entity.DqCheck;
import com.wisedata.core.entity.DsDatasetColumn;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DqCheckEvaluatorTest {

    @Test
    void nullRateUsesProportionNotABusinessAmount() {
        DqCheck check = check(DqRuleCatalog.NULL_RATE, "order_id");
        check.setThreshold(0.01);
        QueryResult sample = rows(
                Map.of("order_id", "A"),
                Map.of("order_id", "B"));
        assertTrue(DqCheckEvaluator.evaluate(check, sample, 2L, LocalDateTime.now()).pass());

        QueryResult withNull = rows(Map.of("order_id", "A"), Map.of());
        assertFalse(DqCheckEvaluator.evaluate(check, withNull, 2L, LocalDateTime.now()).pass());
    }

    @Test
    void valueRangeComparesAgainstMinAndMax() {
        DqCheck check = check(DqRuleCatalog.VALUE_RANGE, "amount");
        check.setMinValue(0d);
        check.setMaxValue(100d);
        assertTrue(DqCheckEvaluator.evaluate(check, rows(Map.of("amount", 80)), 1L, LocalDateTime.now()).pass());
        assertFalse(DqCheckEvaluator.evaluate(check, rows(Map.of("amount", 1000000)), 1L, LocalDateTime.now()).pass());
    }

    @Test
    void enumAndTimeliness() {
        DqCheck allowed = check(DqRuleCatalog.ENUM, "status");
        allowed.setEnumValues("待支付,已支付");
        assertTrue(DqCheckEvaluator.evaluate(allowed, rows(Map.of("status", "已支付")), 1L, LocalDateTime.now()).pass());
        assertFalse(DqCheckEvaluator.evaluate(allowed, rows(Map.of("status", "未知")), 1L, LocalDateTime.now()).pass());

        DqCheck fresh = check(DqRuleCatalog.TIMELINESS, "ordered_at");
        fresh.setMaxLagHours(24);
        LocalDateTime now = LocalDateTime.of(2026, 12, 17, 12, 0);
        assertFalse(DqCheckEvaluator.evaluate(fresh,
                rows(Map.of("ordered_at", "2026-12-01T00:00:00")), 1L, now).pass());
        assertTrue(DqCheckEvaluator.evaluate(fresh,
                rows(Map.of("ordered_at", "2026-12-17T10:00:00")), 1L, now).pass());
    }

    @Test
    void commonLogicsBeyondTheExamples() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 17, 12, 0);

        DqCheck email = check(DqRuleCatalog.PATTERN, "email");
        email.setEnumValues("EMAIL");
        assertTrue(DqCheckEvaluator.evaluate(email, rows(Map.of("email", "a@b.cn")), 1L, now).pass());
        assertFalse(DqCheckEvaluator.evaluate(email, rows(Map.of("email", "not-an-email")), 1L, now).pass());

        DqCheck id = check(DqRuleCatalog.PATTERN, "id_no");
        id.setEnumValues("ID_CN");
        assertTrue(DqCheckEvaluator.evaluate(id, rows(Map.of("id_no", "11010519491231002X")), 1L, now).pass());
        assertFalse(DqCheckEvaluator.evaluate(id, rows(Map.of("id_no", "110105194912310021")), 1L, now).pass());

        DqCheck length = check(DqRuleCatalog.LENGTH, "code");
        length.setMinValue(2d);
        length.setMaxValue(4d);
        assertTrue(DqCheckEvaluator.evaluate(length, rows(Map.of("code", "AB12")), 1L, now).pass());
        assertFalse(DqCheckEvaluator.evaluate(length, rows(Map.of("code", "ABCDE")), 1L, now).pass());

        DqCheck relation = check(DqRuleCatalog.COLUMN_RELATION, "start_at");
        relation.setEnumValues("LTE|end_at");
        assertTrue(DqCheckEvaluator.evaluate(relation,
                rows(Map.of("start_at", "2026-12-01", "end_at", "2026-12-02")), 1L, now).pass());
        assertFalse(DqCheckEvaluator.evaluate(relation,
                rows(Map.of("start_at", "2026-12-03", "end_at", "2026-12-02")), 1L, now).pass());

        DqCheck conditional = check(DqRuleCatalog.CONDITIONAL_PRESENT, "status");
        conditional.setEnumValues("shipped_at|已发货");
        assertTrue(DqCheckEvaluator.evaluate(conditional,
                rows(Map.of("status", "待支付")), 1L, now).pass());
        assertFalse(DqCheckEvaluator.evaluate(conditional,
                rows(Map.of("status", "已发货")), 1L, now).pass());

        DqCheck future = check(DqRuleCatalog.NOT_FUTURE, "ordered_at");
        future.setMaxLagHours(0);
        assertFalse(DqCheckEvaluator.evaluate(future,
                rows(Map.of("ordered_at", "2026-12-18T00:00:00")), 1L, now).pass());

        DqCheck duplicate = check(DqRuleCatalog.ROW_DUPLICATE, null);
        duplicate.setThreshold(0d);
        assertFalse(DqCheckEvaluator.evaluate(duplicate,
                rows(Map.of("id", "1"), Map.of("id", "1")), 2L, now).pass());

        DqCheck stale = check(DqRuleCatalog.STALE_SHARE, "ordered_at");
        stale.setMaxLagHours(24);
        stale.setThreshold(0d);
        assertFalse(DqCheckEvaluator.evaluate(stale,
                rows(Map.of("ordered_at", "2026-12-01T00:00:00")), 1L, now).pass());
    }

    @Test
    void aiKeepsFieldRelationWhenBothColumnsExist() {
        QualityRuleAiService ai = new QualityRuleAiService(null, null, new ObjectMapper());
        DsDatasetColumn start = new DsDatasetColumn();
        start.setColumnName("start_at");
        DsDatasetColumn end = new DsDatasetColumn();
        end.setColumnName("end_at");
        end.setColumnAlias("结束时间");
        String raw = """
                {"rules":[
                  {"name":"开始不晚于结束","ruleType":"COLUMN_RELATION","columnName":"start_at","enumValues":"LTE|结束时间","severity":"WEAK"}
                ]}
                """;
        List<DqCheck> checks = ai.sanitize(raw, List.of(start, end));
        assertEquals(1, checks.size());
        assertEquals("LTE|end_at", checks.getFirst().getEnumValues());
    }

    @Test
    void aiDropsRulesThatDoNotMatchColumns() {
        QualityRuleAiService ai = new QualityRuleAiService(null, null, new ObjectMapper());
        DsDatasetColumn amount = new DsDatasetColumn();
        amount.setColumnName("amount");
        amount.setColumnAlias("销售额");
        String raw = """
                {"rules":[
                  {"name":"销售额范围","ruleType":"VALUE_RANGE","columnName":"销售额","severity":"STRONG","minValue":0,"maxValue":1000000},
                  {"name":"不存在","ruleType":"NULL_RATE","columnName":"ghost","threshold":0}
                ]}
                """;
        List<DqCheck> checks = ai.sanitize(raw, List.of(amount));
        assertEquals(1, checks.size());
        assertEquals("amount", checks.getFirst().getColumnName());
        assertEquals("STRONG", checks.getFirst().getSeverity());
        assertTrue(ai.sanitize("无法理解", List.of(amount)).isEmpty());
    }

    private static DqCheck check(String type, String column) {
        DqCheck check = new DqCheck();
        check.setRuleType(type);
        check.setColumnName(column);
        check.setSeverity("STRONG");
        return check;
    }

    @SafeVarargs
    private static QueryResult rows(Map<String, Object>... rows) {
        return QueryResult.builder().rows(List.of(rows)).totalRows(rows.length).build();
    }
}
