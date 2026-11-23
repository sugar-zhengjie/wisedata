package com.wisedata.harness.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("harness_session_principal")
public class HarnessSessionPrincipal {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String sessionKey;
    private String principalId;
    private String displayName;
    private LocalDateTime createdAt;
}