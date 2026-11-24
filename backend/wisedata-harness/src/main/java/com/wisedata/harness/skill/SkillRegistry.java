package com.wisedata.harness.skill;

import com.wisedata.harness.tool.ToolHandler;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Service
public class SkillRegistry {

    private final List<SkillDescriptor> catalog;

    public SkillRegistry(List<ToolHandler> toolHandlers) {
        List<String> tools = toolHandlers.stream().map(ToolHandler::toolName).toList();
        catalog = new ArrayList<>(List.of(
                SkillDescriptor.builder()
                        .id("skill.clarify")
                        .name("查询澄清")
                        .lineOfBusiness("analytics")
                        .description("统一澄清问数与 ETL 自然语言需求")
                        .toolNames(new String[] {})
                        .build(),
                SkillDescriptor.builder()
                        .id("skill.analytics.readonly")
                        .name("只读问数")
                        .lineOfBusiness("analytics")
                        .description("数据集预览与图表规格生成")
                        .toolNames(tools.stream().filter(t -> t.startsWith("analytics.")).toArray(String[]::new))
                        .build(),
                SkillDescriptor.builder()
                        .id("skill.catalog.ingest")
                        .name("Volume 摄取")
                        .lineOfBusiness("engineering")
                        .description("目录登记与多模态文件摄取")
                        .toolNames(tools.stream().filter(t -> t.startsWith("catalog.")).toArray(String[]::new))
                        .build(),
                SkillDescriptor.builder()
                        .id("skill.semantic.draft")
                        .name("语义建模")
                        .lineOfBusiness("governance")
                        .description("指标/本体草案与绑定")
                        .toolNames(new String[] {})
                        .build(),
                SkillDescriptor.builder()
                        .id("skill.governance.approve")
                        .name("治理审批")
                        .lineOfBusiness("governance")
                        .description("口径校验与发布闸门")
                        .toolNames(new String[] {})
                        .build()
        ));
        if (catalog.stream().noneMatch(s -> s.getToolNames() != null && s.getToolNames().length > 0)) {
            catalog.get(1).setToolNames(tools.toArray(new String[0]));
        }
    }

    public List<SkillDescriptor> listAll() {
        return catalog;
    }

    public List<SkillDescriptor> byLineOfBusiness(String lob) {
        return catalog.stream()
                .filter(s -> lob == null || lob.equals(s.getLineOfBusiness()))
                .toList();
    }
}