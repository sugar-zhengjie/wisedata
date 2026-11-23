package com.wisedata.server.auth;

import com.wisedata.common.auth.ProjectRole;
import com.wisedata.core.auth.PlatformUserService;
import com.wisedata.core.auth.ProjectMemberService;
import com.wisedata.server.config.SecurityProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class DefaultAdminBootstrap implements ApplicationRunner {

    private final PlatformUserService platformUserService;
    private final SecurityProperties securityProperties;
    private final ProjectMemberService projectMemberService;

    @Override
    public void run(ApplicationArguments args) {
        if (platformUserService.countUsers() > 0) {
            return;
        }
        try {
            var user = platformUserService.ensureAdminUser(
                    securityProperties.getDefaultAdminUsername(),
                    securityProperties.getDefaultAdminPassword(),
                    securityProperties.getDefaultAdminDisplayName());
            projectMemberService.addOrUpdate(1L, user.getId(), ProjectRole.OWNER);
            log.info("Created default platform admin user '{}'", securityProperties.getDefaultAdminUsername());
        } catch (Exception e) {
            log.warn("Default admin bootstrap skipped (run schema-platform-iam.sql first): {}", e.getMessage());
        }
    }
}