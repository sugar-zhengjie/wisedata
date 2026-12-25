package com.wisedata.harness.ask;

import java.util.Map;

/** 问数侧「是否自动创建数仓」等会话级偏好（存 harness slots）。 */
public final class AskWarehousePreferences {

    public static final String SLOT_AUTO_CREATE_WAREHOUSE = "askAutoCreateWarehouse";

    private AskWarehousePreferences() {
    }

    /** 未写入会话槽时默认 false：即席问数优先，建仓需用户显式开启「自动入仓」。 */
    public static boolean autoCreateWarehouse(Map<String, Object> slots) {
        if (slots == null) {
            return false;
        }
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