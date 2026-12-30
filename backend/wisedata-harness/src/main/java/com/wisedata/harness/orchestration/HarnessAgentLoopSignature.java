package com.wisedata.harness.orchestration;

import com.wisedata.common.agent.AgentLoopDirective;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;

import java.util.Objects;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Harness 多 Agent 同步循环的「步骤指纹」，用于检测连续重复（无进展）。
 */
public final class HarnessAgentLoopSignature {

    private HarnessAgentLoopSignature() {
    }

    public static String stepSignature(AgentLoopDirective directive, AgentResponse response) {
        if (directive == null || directive.getNextAgent() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(directive.getNextAgent().name());
        if (response != null && response.getCommands() != null) {
            TreeSet<String> cmdKeys = response.getCommands().stream()
                    .map(c -> c.getCommandType() + "->" + (c.getTargetAgent() == null ? "" : c.getTargetAgent().name()))
                    .collect(Collectors.toCollection(TreeSet::new));
            for (String k : cmdKeys) {
                sb.append("|cmd:").append(k);
            }
        }
        if (response != null && response.getEvents() != null) {
            TreeSet<String> types = response.getEvents().stream()
                    .map(ConversationEvent::getType)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toCollection(TreeSet::new));
            for (String t : types) {
                sb.append("|ev:").append(t);
            }
        }
        if (response != null && response.getHandoffAgent() != null) {
            sb.append("|ho:").append(response.getHandoffAgent().name());
        }
        return sb.toString();
    }
}