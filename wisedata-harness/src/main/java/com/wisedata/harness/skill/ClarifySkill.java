package com.wisedata.harness.skill;

import org.springframework.stereotype.Component;

/**
 * Shared clarify/normalize hints for analytics and ETL (full LLM wiring in agent modules).
 */
@Component
public class ClarifySkill {

    public String buildClarifyHint(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return "请补充您要查询的指标、时间范围和维度。";
        }
        return "已记录问题要点，将结合术语库与语义层解析: " + userMessage;
    }
}