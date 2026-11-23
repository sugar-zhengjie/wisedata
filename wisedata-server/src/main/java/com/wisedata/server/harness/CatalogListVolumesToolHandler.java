package com.wisedata.server.harness;

import com.wisedata.core.catalog.VolumeCatalogService;
import com.wisedata.harness.tool.ToolHandler;
import com.wisedata.harness.tool.ToolInvocation;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CatalogListVolumesToolHandler implements ToolHandler {

    private final VolumeCatalogService volumeCatalogService;

    @Override
    public String toolName() {
        return "catalog.listVolumes";
    }

    @Override
    public Object invoke(ToolInvocation invocation) {
        return volumeCatalogService.listVolumes();
    }
}