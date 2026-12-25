package com.wisedata.common.web;

/**
 * 统一分页参数（页码从 1 开始）。
 */
public record PageQuery(long page, long size) {

    public static final long DEFAULT_PAGE = 1L;
    public static final long DEFAULT_SIZE = 20L;
    public static final long MAX_SIZE = 200L;

    public static PageQuery of(Long page, Long size) {
        long p = page == null || page < 1 ? DEFAULT_PAGE : page;
        long s = size == null || size < 1 ? DEFAULT_SIZE : Math.min(size, MAX_SIZE);
        return new PageQuery(p, s);
    }

    public long offset() {
        return (page - 1) * size;
    }
}