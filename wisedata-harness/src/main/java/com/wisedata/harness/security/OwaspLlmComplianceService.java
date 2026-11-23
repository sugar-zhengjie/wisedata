package com.wisedata.harness.security;

import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class OwaspLlmComplianceService {

    public List<Map<String, Object>> coverageMatrix() {
        return List.of(
                row("LLM01", "提示注入", "InputGuardrailService + 实时阻断", true),
                row("LLM02", "不安全输出", "OutputGuardrailService + 凭据打码", true),
                row("LLM03", "训练数据/供应链", "SupplyChainReporter + BOM API", true),
                row("LLM04", "模型 DoS", "HarnessRateLimitFilter + 输入长度", true),
                row("LLM05", "授权/OBO", "ObOService + api-key-scopes + PolicyEngine", true),
                row("LLM06", "敏感泄露", "OutputGuardrailService + SensitiveDataSanitizer", true),
                row("LLM07", "不安全插件", "ToolGateway + PolicyEngine + SqlSafetyChecker", true),
                row("LLM08", "过度代理", "IntentValidator + 只读问数 + TripleFactorGate", true),
                row("LLM09", "过度依赖", "Eval/Golden + 语义层 NL2SQL", true),
                row("LLM10", "模型窃取", "RateLimit + API Key + 无模型权重导出", true));
    }

    private Map<String, Object> row(String id, String name, String control, boolean implemented) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("control", control);
        m.put("implemented", implemented);
        return m;
    }
}