package com.wisedata.common.web;

import java.util.Collections;
import java.util.List;

/**
 * 内存列表分页（小数据量或无法下推 SQL 时使用）。
 */
public final class MemoryPages {

    private MemoryPages() {
    }

    public static <T> PageResult<T> slice(List<T> all, PageQuery query) {
        if (all == null || all.isEmpty()) {
            return PageResult.of(0, query.page(), query.size(), List.of());
        }
        long total = all.size();
        int from = (int) Math.min(query.offset(), total);
        int to = (int) Math.min(from + query.size(), total);
        if (from >= to) {
            return PageResult.of(total, query.page(), query.size(), List.of());
        }
        return PageResult.of(total, query.page(), query.size(), List.copyOf(all.subList(from, to)));
    }

    public static <T> PageResult<T> singlePage(List<T> all) {
        if (all == null) {
            return PageResult.of(0, 1, PageQuery.DEFAULT_SIZE, Collections.emptyList());
        }
        return PageResult.of(all.size(), 1, Math.max(all.size(), 1), all);
    }
}