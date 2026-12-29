package com.wisedata.core.analytics.graph;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class AskGraphClarifyMergeTest {

    @Test
    void mergeAppendsClarification() {
        String merged = AskGraphClarifyMerge.merge("各区域销售额", "只看华东");
        assertTrue(merged.contains("各区域销售额"));
        assertTrue(merged.contains("只看华东"));
    }
}