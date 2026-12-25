package com.wisedata.common.bi;

/** 问数会话删除 BI 报表后，阻止再次自动写入 bi_report。 */
public interface BiChartAutoSaveGate {

    boolean allowPersist(String sessionKey);
}