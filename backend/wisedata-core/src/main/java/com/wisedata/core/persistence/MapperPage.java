package com.wisedata.core.persistence;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;

/**
 * MyBatis-Plus 分页查询封装。
 */
public final class MapperPage {

    private MapperPage() {
    }

    public static <T> Page<T> toMybatisPage(PageQuery query) {
        return new Page<>(query.page(), query.size());
    }

    public static <T> PageResult<T> from(IPage<T> page) {
        return PageResult.of(page.getTotal(), page.getCurrent(), page.getSize(), page.getRecords());
    }

    public static <T> PageResult<T> select(BaseMapper<T> mapper, Wrapper<T> wrapper, PageQuery query) {
        return from(mapper.selectPage(toMybatisPage(query), wrapper));
    }
}