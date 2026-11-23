package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("volume_artifact")
public class VolumeArtifact {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long volumeId;
    private Long ingestJobId;
    private String artifactType;
    private String refKey;
    private String payloadJson;
    private LocalDateTime createdAt;
}