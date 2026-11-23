package com.wisedata.harness.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("harness_sop")
public class HarnessSop {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String title;
    private String category;
    private String content;
    private String lineOfBusiness;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}