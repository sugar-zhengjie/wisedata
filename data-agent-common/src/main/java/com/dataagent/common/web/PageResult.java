package com.dataagent.common.web;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageResult<T> {

    private long total;
    private long page;
    private long size;
    private List<T> records;

    /**
     * 构造分页结果对象。
     *
     * @param total   总记录数
     * @param page    当前页码
     * @param size    每页大小
     * @param records 当前页数据
     * @param <T>     记录类型
     * @return 分页结果
     */
    public static <T> PageResult<T> of(long total, long page, long size, List<T> records) {
        return new PageResult<>(total, page, size, records);
    }
}
