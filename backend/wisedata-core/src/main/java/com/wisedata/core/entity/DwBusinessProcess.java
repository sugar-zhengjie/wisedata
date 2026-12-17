package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("dw_business_process")
public class DwBusinessProcess {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private Long domainId;
    private String code;
    private String name;
    private String owner;
    private String description;
    private LocalDateTime createdAt;
}