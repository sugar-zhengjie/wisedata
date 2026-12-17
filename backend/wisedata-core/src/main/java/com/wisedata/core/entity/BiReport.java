package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("bi_report")
public class BiReport {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String sessionKey;
    private String question;
    private String title;
    private String chartType;
    private String chartJson;
    private LocalDateTime createdAt;
}
