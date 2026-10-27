package com.dataagent.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.dataagent")
public class DataAgentApplication {

    /**
     * 应用入口，启动 Spring Boot 容器。
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        SpringApplication.run(DataAgentApplication.class, args);
    }
}
