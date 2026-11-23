package com.wisedata.harness.tool;

public interface ToolHandler {
    String toolName();

    Object invoke(ToolInvocation invocation);
}