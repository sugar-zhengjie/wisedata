package com.wisedata.harness.autonomy;

import com.wisedata.harness.ask.AskWarehousePreferences;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Map;

@Component
@RequiredArgsConstructor
public class HarnessAutonomyPolicy {

    public static final String SLOT_AUTONOMY_LEVEL = "agentAutonomyLevel";

    private final HarnessSessionService sessionService;

    public AgentAutonomyLevel resolve(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return AgentAutonomyLevel.L1_READ_ONLY_ASK;
        }
        return resolveFromSlots(sessionService.getSlots(sessionId));
    }

    /**
     * 会话槽 → 级别：显式 {@link #SLOT_AUTONOMY_LEVEL} 优先；否则「自动入仓」开 → L2。
     */
    public static AgentAutonomyLevel resolveFromSlots(Map<String, Object> slots) {
        if (slots == null || slots.isEmpty()) {
            return AgentAutonomyLevel.L1_READ_ONLY_ASK;
        }
        if (slots.get(SLOT_AUTONOMY_LEVEL) != null) {
            return AgentAutonomyLevel.from(slots.get(SLOT_AUTONOMY_LEVEL));
        }
        if (AskWarehousePreferences.legacyAutoCreateFlag(slots)) {
            return AgentAutonomyLevel.L2_AUTO_ETL_DRAFT;
        }
        return AgentAutonomyLevel.L1_READ_ONLY_ASK;
    }

    public boolean allowsAutoWarehouse(String sessionId) {
        return allowsEtlMaterialize(sessionId);
    }

    public boolean allowsEtlMaterialize(String sessionId) {
        return resolve(sessionId).allowsEtlMaterialize();
    }

    public boolean allowsEtlMaterialize(Map<String, Object> slots) {
        return resolveFromSlots(slots).allowsEtlMaterialize();
    }

    public boolean allowsEtlJobRun(String sessionId) {
        return resolve(sessionId).allowsEtlJobRun();
    }

    public boolean allowsEtlJobRun(Map<String, Object> slots) {
        return resolveFromSlots(slots).allowsEtlJobRun();
    }
}