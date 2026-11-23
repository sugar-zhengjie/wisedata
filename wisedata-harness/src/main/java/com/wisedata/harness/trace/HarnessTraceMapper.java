package com.wisedata.harness.trace;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface HarnessTraceMapper extends BaseMapper<HarnessTraceSpan> {
}