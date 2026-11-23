package com.wisedata.core.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wisedata.core.entity.IngestJob;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface IngestJobMapper extends BaseMapper<IngestJob> {
}