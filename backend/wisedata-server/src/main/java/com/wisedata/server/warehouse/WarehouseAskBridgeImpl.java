package com.wisedata.server.warehouse;

import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.orchestration.WarehouseAskBridge;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class WarehouseAskBridgeImpl implements WarehouseAskBridge {

    private final WarehouseAskService warehouseAskService;

    @Override
    public boolean supports(String userMessage) {
        if (userMessage == null) {
            return false;
        }
        String t = userMessage.toLowerCase(Locale.ROOT);
        return t.contains("建仓") || t.contains("数仓") || t.contains("分层")
                || t.contains("ods") || t.contains("dwd") || t.contains("dws")
                || t.contains("问数建仓") || t.contains("补层");
    }

    @Override
    public Optional<AgentResponse> handle(AgentRequest request) {
        return Optional.of(warehouseAskService.handle(request.getUserMessage(), request.getSessionId()));
    }
}