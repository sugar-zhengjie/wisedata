package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("std_code_value")
public class StdCodeValue {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long setId;
    private String valueCode;
    private String valueLabel;
    private Integer sortOrder;
    private Boolean enabled;
}