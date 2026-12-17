package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("std_field")
public class StdField {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private String code;
    private String name;
    private String dataType;
    private Integer maxLength;
    private String piiLevel;
    private String definition;
}