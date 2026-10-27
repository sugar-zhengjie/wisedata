package com.dataagent.core.context;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Map;

/**
 * 空实现的上下文槽位提供者，上下文功能关闭时使用。
 */
@Component
@ConditionalOnProperty(name = "data-agent.context.enabled", havingValue = "false", matchIfMissing = true)
public class NoOpContextSlotProvider implements ContextSlotProvider {

    /**
     * 返回空槽位映射。
     *
     * @param sessionId 会话 ID
     * @param flowId    流程 ID
     * @param nodeId    节点 ID
     * @return 空 Map
     */
    @Override
    public Map<String, Object> buildSlots(String sessionId, Long flowId, Long nodeId) {
        return Collections.emptyMap();
    }
}
