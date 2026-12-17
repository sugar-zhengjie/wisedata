package com.wisedata.common.enums;

public enum DatasetLayer {
    ODS,
    DWD,
    DWS,
    DIM,
    ADS,
    /** ETL 流程节点中间结果（数仓物理表，按 flow+node 绑定） */
    ETL;

    /** 可参与业务术语、语义模型、Schema 向量与问数的数仓分层 */
    public static boolean isWarehouseSemanticLayer(String layer) {
        if (layer == null || layer.isBlank()) {
            return false;
        }
        String l = layer.trim().toUpperCase(java.util.Locale.ROOT);
        return switch (l) {
            case "ODS", "DWD", "DWS", "DIM", "ADS" -> true;
            default -> false;
        };
    }

    public static boolean isEtlProcessLayer(String layer) {
        return layer != null && ETL.name().equalsIgnoreCase(layer.trim());
    }
}
