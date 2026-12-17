package com.wisedata.common.workflow;

import java.util.Map;

/**
 * 问数 / 建仓链路的可观测埋点；Harness 写入会话槽，Core 在检索等环节可选调用。
 */
public interface WorkflowTraceRecorder {

    void reset(String sessionId);

    /** 开始跨度，返回 nodeId。 */
    String openSpan(String sessionId, String kind, String label, String parentId, Map<String, Object> meta);

  void closeSpan(String sessionId, String nodeId, String status, String summary, Map<String, Object> meta);

    void record(String sessionId, String kind, String label, String status, String summary,
                String parentId, Map<String, Object> meta);
}