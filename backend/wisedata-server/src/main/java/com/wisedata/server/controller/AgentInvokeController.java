package com.wisedata.server.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.AgentType;
import com.wisedata.common.web.R;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.orchestration.OrchestratorService;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 独立调用领域 Agent：与问数会话 API 相同走 {@link OrchestratorService} / Harness 策略与 Agent Loop。
 */
@RestController
@RequestMapping("/api/harness/agents")
@RequiredArgsConstructor
public class AgentInvokeController {

    private final OrchestratorService orchestratorService;
    private final ObjectMapper objectMapper;

    @PostMapping("/{agentType}/invoke")
    public R<AgentResponse> invoke(@PathVariable String agentType, @RequestBody Map<String, Object> body) {
        if (ProjectContextHolder.get() == null || ProjectContextHolder.get().projectId() == null) {
            return R.fail(401, "需要项目上下文（与问数 API 相同的 X-Project-Id / Filter）");
        }
        AgentType type;
        try {
            type = AgentType.valueOf(agentType.toUpperCase());
        } catch (IllegalArgumentException ex) {
            return R.fail("未知 Agent: " + agentType);
        }
        AgentRequest request = AgentRequest.builder()
                .sessionId(stringVal(body.get("sessionId")))
                .userMessage(stringVal(body.get("message")))
                .hintedAgent(type)
                .triggerBy(stringVal(body.get("triggerBy")) != null ? stringVal(body.get("triggerBy")) : "api-invoke")
                .commands(parseCommands(body.get("commands")))
                .constraints(parseConstraints(body.get("constraints")))
                .build();
        if (!StringUtils.hasText(request.getUserMessage()) && request.getCommands().isEmpty()) {
            return R.fail("message 或 commands 至少一项必填");
        }
        AgentResponse response = orchestratorService.dispatch(request);
        return R.ok(response);
    }

  @SuppressWarnings("unchecked")
    private Map<String, Object> parseConstraints(Object raw) {
        if (raw instanceof Map<?, ?> m) {
            return (Map<String, Object>) m;
        }
        return null;
    }

    private List<AgentCommand> parseCommands(Object raw) {
        if (raw == null) {
            return List.of();
        }
        try {
            return objectMapper.convertValue(raw, new TypeReference<List<AgentCommand>>() {
            });
        } catch (IllegalArgumentException ex) {
            return new ArrayList<>();
        }
    }

    private static String stringVal(Object o) {
        return o == null ? null : o.toString();
    }
}