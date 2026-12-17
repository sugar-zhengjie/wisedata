package com.wisedata.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication(scanBasePackages = "com.wisedata")
public class WiseDataApplication {

    /**
     * 应用入口，启动 Spring Boot 容器。
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        SpringApplication.run(WiseDataApplication.class, args);
    }
}
