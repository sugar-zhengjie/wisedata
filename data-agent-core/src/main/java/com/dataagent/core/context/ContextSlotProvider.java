package com.dataagent.core.context;

import java.util.Collections;
import java.util.Map;

/**
 * 上下文槽位提供者，为 Agent 会话注入运行时变量。
 */
public interface ContextSlotProvider {

    /**
     * 构建当前会话的上下文槽位。
     *
     * @param sessionId 会话 ID
     * @param flowId    流程 ID，可为 null
     * @param nodeId    节点 ID，可为 null
     * @return 槽位键值对
     */
    Map<String, Object> buildSlots(String sessionId, Long flowId, Long nodeId);
}
