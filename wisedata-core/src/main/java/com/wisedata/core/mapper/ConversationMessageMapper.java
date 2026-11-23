package com.wisedata.core.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wisedata.core.entity.ConversationMessage;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ConversationMessageMapper extends BaseMapper<ConversationMessage> {
}