package com.wisedata.etl.flow;

import com.wisedata.etl.flow.dto.FlowSaveRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * AI 构图 / 保存流程前的统一收口：补齐 UNION、修正 JOIN 下游列名 {@code r_*} 引用。
 */
@Component
@RequiredArgsConstructor
public class EtlFlowGraphPostProcessor {

    private final EtlFlowJoinColumnRefSanitizer joinColumnRefSanitizer;

    public void polish(FlowSaveRequest graph) {
        if (graph == null) {
            return;
        }
        EtlFlowNodeFieldSanitizer.normalizeGraph(graph);
        // 多轮：先改正当前节点配置，再按更新后的上游「产出列」修正下游（JOIN 后统一 r_ 名）
        for (int i = 0; i < 3; i++) {
            joinColumnRefSanitizer.rewriteSaveRequest(graph);
        }
    }
}