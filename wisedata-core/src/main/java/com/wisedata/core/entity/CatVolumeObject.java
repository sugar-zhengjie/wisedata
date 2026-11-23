package com.wisedata.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("cat_volume_object")
public class CatVolumeObject {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long volumeId;
    private String relativePath;
    private Long sizeBytes;
    private String contentType;
    private String checksum;
    private LocalDateTime mtime;
    private LocalDateTime createdAt;
}