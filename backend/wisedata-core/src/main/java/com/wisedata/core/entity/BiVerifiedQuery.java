package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("bi_verified_query")
public class BiVerifiedQuery {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String question;
    private String queryJson;
    private LocalDateTime createdAt;
}
