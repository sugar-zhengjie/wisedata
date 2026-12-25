package com.wisedata.core.persistence;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import org.springframework.util.StringUtils;

/**
 * 列表 keyword 参数：对多个字段做 OR LIKE。
 */
public final class KeywordFilters {

    private KeywordFilters() {
    }

    @SafeVarargs
    public static <T> void applyOrLike(LambdaQueryWrapper<T> wrapper, String keyword, SFunction<T, ?>... columns) {
        if (wrapper == null || columns == null || columns.length == 0 || !StringUtils.hasText(keyword)) {
            return;
        }
        String k = keyword.trim();
        wrapper.and(w -> {
            for (int i = 0; i < columns.length; i++) {
                if (i == 0) {
                    w.like(columns[i], k);
                } else {
                    w.or().like(columns[i], k);
                }
            }
        });
    }
}