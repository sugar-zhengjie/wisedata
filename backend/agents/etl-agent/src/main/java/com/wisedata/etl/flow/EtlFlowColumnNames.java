package com.wisedata.etl.flow;

import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * JOIN 后右表物理列名为 {@code r_<右表列名>}；配置/推演时把裸名解析为实际上游存在的列名。
 */
public final class EtlFlowColumnNames {

    private EtlFlowColumnNames() {
    }

    public static String resolvePhysical(String name, Collection<String> available) {
        if (!StringUtils.hasText(name) || available == null || available.isEmpty()) {
            return name;
        }
        String c = name.trim();
        Set<String> set = available instanceof Set
                ? (Set<String>) available
                : new LinkedHashSet<>(available);
        if (set.contains(c)) {
            return c;
        }
        String prefixed = "r_" + c;
        if (set.contains(prefixed)) {
            return prefixed;
        }
        return c;
    }

    public static Set<String> resolvePhysicalAll(Collection<String> names, Collection<String> available) {
        if (names == null) {
            return Set.of();
        }
        return names.stream()
                .map(n -> resolvePhysical(n, available))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}