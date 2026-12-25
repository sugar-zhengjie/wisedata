package com.wisedata.server.warehouse;

import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.core.warehouse.HarnessWorkflowUserIntent;
import com.wisedata.harness.orchestration.AnalyticsIntentMatcher;
import com.wisedata.harness.orchestration.WarehouseAskBridge;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class WarehouseAskBridgeImpl implements WarehouseAskBridge {

    private final WarehouseAskService warehouseAskService;
    private final AnalyticsIntentMatcher analyticsIntentMatcher;

    @Override
    public boolean supports(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return false;
        }
        String t = userMessage.toLowerCase(Locale.ROOT);
        // 业务问数（含「分层展示」等统计分层）不得因「分层」二字误建仓
        if (analyticsIntentMatcher.looksLikeAnalytics(userMessage)
                || HarnessWorkflowUserIntent.looksLikeFreshAnalyticsQuestion(userMessage)) {
            return false;
        }
        boolean explicitWarehouse = t.contains("建仓") || t.contains("数仓") || t.contains("问数建仓")
                || t.contains("补层") || t.contains("数仓分层");
        if (explicitWarehouse) {
            return true;
        }
        return t.contains("ods") || t.contains("dwd") || t.contains("dws");
    }

    @Override
    public Optional<AgentResponse> handle(AgentRequest request) {
        return Optional.of(warehouseAskService.handle(request.getUserMessage(), request.getSessionId()));
    }
}