package com.wisedata.harness.tool;

import lombok.Builder;
import lombok.Data;

import java.util.Map;

@Data
@Builder
public class ToolInvocation {
    private String toolName;
    private Map<String, Object> args;
    private ToolContext context;
}