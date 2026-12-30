package com.wisedata.harness.ask;

import com.wisedata.harness.autonomy.AgentAutonomyLevel;
import com.wisedata.harness.autonomy.HarnessAutonomyPolicy;

import java.util.Map;

/** 问数侧「是否自动创建数仓」等会话级偏好（存 harness slots）。 */
public final class AskWarehousePreferences {

    public static final String SLOT_AUTO_CREATE_WAREHOUSE = "askAutoCreateWarehouse";

    private AskWarehousePreferences() {
    }

    /** 未写入会话槽时默认 false：即席问数优先，建仓需 L2+ 或显式「自动入仓」。 */
    public static boolean autoCreateWarehouse(Map<String, Object> slots) {
        return HarnessAutonomyPolicy.resolveFromSlots(slots).allowsEtlMaterialize();
    }

    /** 是否允许 Harness 链自动 {@code etl.run_full}（L3）。 */
    public static boolean autoRunEtlJob(Map<String, Object> slots) {
        return HarnessAutonomyPolicy.resolveFromSlots(slots).allowsEtlJobRun();
    }

    public static AgentAutonomyLevel autonomyLevel(Map<String, Object> slots) {
        return HarnessAutonomyPolicy.resolveFromSlots(slots);
    }

    /** 仅解析旧槽位 {@link #SLOT_AUTO_CREATE_WAREHOUSE}，无显式 autonomy 时使用。 */
    public static boolean legacyAutoCreateFlag(Map<String, Object> slots) {
        Object v = slots.get(SLOT_AUTO_CREATE_WAREHOUSE);
        if (v == null) {
            return false;
        }
        if (v instanceof Boolean b) {
            return b;
        }
        return !"false".equalsIgnoreCase(String.valueOf(v).trim());
    }

    public static Object slotValue(boolean autoCreateWarehouse) {
        return autoCreateWarehouse;
    }
}