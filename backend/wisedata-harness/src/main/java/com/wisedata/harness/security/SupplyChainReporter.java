package com.wisedata.harness.security;

import org.springframework.boot.SpringBootVersion;
import org.springframework.core.SpringVersion;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class SupplyChainReporter {

    public Map<String, String> billOfMaterials() {
        Map<String, String> bom = new LinkedHashMap<>();
        bom.put("java.version", System.getProperty("java.version"));
        bom.put("spring.framework", SpringVersion.getVersion());
        bom.put("spring.boot", SpringBootVersion.getVersion());
        bom.put("wisedata.harness", "0.0.1-SNAPSHOT");
        bom.put("spring-ai", "2.1.0");
        bom.put("spring-ai-alibaba", "2.1.0.1");
        bom.put("mybatis-plus", "3.5.19");
        bom.put("note", "Run OWASP Dependency-Check in CI for full CVE scan");
        return bom;
    }
}