package com.wisedata.core.quality;

import com.wisedata.core.quality.dto.DqRuleSpec;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class DqYamlRuleParser {

    @SuppressWarnings("unchecked")
    public List<DqRuleSpec> parse(String yamlBody) {
        if (yamlBody == null || yamlBody.isBlank()) {
            return List.of();
        }
        Object root = new Yaml().load(yamlBody);
        if (!(root instanceof Map<?, ?> map)) {
            return List.of();
        }
        Object rules = map.get("rules");
        if (!(rules instanceof List<?> list)) {
            return List.of();
        }
        List<DqRuleSpec> out = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> m) {
                DqRuleSpec spec = new DqRuleSpec();
                spec.setId(stringVal(m.get("id")));
                spec.setType(stringVal(m.get("type")));
                spec.setDatasetId(longVal(m.get("datasetId")));
                spec.setColumn(stringVal(m.get("column")));
                spec.setThreshold(doubleVal(m.get("threshold")));
                spec.setSql(stringVal(m.get("sql")));
                if (m.get("params") instanceof Map<?, ?> p) {
                    spec.setParams((Map<String, Object>) p);
                }
                out.add(spec);
            }
        }
        return out;
    }

    private String stringVal(Object o) {
        return o != null ? String.valueOf(o) : null;
    }

    private Long longVal(Object o) {
        if (o instanceof Number n) {
            return n.longValue();
        }
        return null;
    }

    private Double doubleVal(Object o) {
        if (o instanceof Number n) {
            return n.doubleValue();
        }
        return null;
    }
}