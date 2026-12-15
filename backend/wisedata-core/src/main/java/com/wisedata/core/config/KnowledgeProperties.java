package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "wisedata.knowledge")
public class KnowledgeProperties {

    private String storagePath = "./data/knowledge";

    /** 单文件最大字节数（分片上传累计上限） */
    private long maxFileBytes = 5L * 1024 * 1024 * 1024;

    /** 分片大小；单次 HTTP 只传该大小，避免超大 multipart */
    private int chunkSizeBytes = 8 * 1024 * 1024;

    /** 小于该值可走传统 multipart 直传（需 spring.servlet.multipart 足够大） */
    private long directMultipartMaxBytes = 32L * 1024 * 1024;
}