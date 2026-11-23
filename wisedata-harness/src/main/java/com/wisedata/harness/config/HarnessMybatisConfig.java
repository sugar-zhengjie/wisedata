package com.wisedata.harness.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

@Configuration
@MapperScan({
        "com.wisedata.harness.persistence",
        "com.wisedata.harness.trace",
        "com.wisedata.harness.**.mapper",
})
public class HarnessMybatisConfig {
}