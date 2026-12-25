package com.wisedata.server.auth;

import com.wisedata.core.auth.SysIamService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class IamCatalogBootstrap implements ApplicationRunner {

    private final SysIamService sysIamService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            sysIamService.ensureCatalog();
            log.info("IAM catalog (menus/roles) ready");
        } catch (Exception e) {
            log.warn("IAM catalog bootstrap skipped: {}", e.getMessage());
        }
    }
}