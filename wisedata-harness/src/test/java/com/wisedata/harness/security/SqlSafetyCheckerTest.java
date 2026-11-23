package com.wisedata.harness.security;

import com.wisedata.core.config.HarnessProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SqlSafetyCheckerTest {

    @Test
    void blocksDdl() {
        HarnessProperties p = new HarnessProperties();
        SqlSafetyChecker checker = new SqlSafetyChecker(p);
        assertFalse(checker.checkSqlFragment("DROP TABLE users").isAllowed());
    }

    @Test
    void allowsSelect() {
        HarnessProperties p = new HarnessProperties();
        SqlSafetyChecker checker = new SqlSafetyChecker(p);
        assertTrue(checker.checkSqlFragment("SELECT id FROM sales WHERE dt > 1").isAllowed());
    }
}