package com.wisedata.server.auth;

import com.wisedata.common.auth.ProjectRole;
import com.wisedata.common.auth.SystemAdminAccount;
import com.wisedata.core.auth.PlatformUserService;
import com.wisedata.core.auth.ProjectMemberService;
import com.wisedata.core.entity.PlatformUser;
import com.wisedata.server.config.SecurityProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class DefaultAdminBootstrap implements ApplicationRunner {

    private final PlatformUserService platformUserService;
    private final SecurityProperties securityProperties;
    private final ProjectMemberService projectMemberService;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(ApplicationArguments args) {
        migrateLegacyAdminPassword();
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
            log.warn("Default admin bootstrap skipped (run mysql-wise_data-bootstrap.sql first): {}", e.getMessage());
        }
    }

    /** 将仍为默认 admin123 的系统 admin 口令升级为配置中的新默认口令（仅一次） */
    private void migrateLegacyAdminPassword() {
        try {
            PlatformUser admin = platformUserService.findByUsername(SystemAdminAccount.USERNAME);
            if (admin == null || admin.getPasswordHash() == null) {
                return;
            }
            if (!passwordEncoder.matches("admin123", admin.getPasswordHash())) {
                return;
            }
            String next = securityProperties.getDefaultAdminPassword();
            if (next == null || next.isBlank() || "admin123".equals(next)) {
                return;
            }
            platformUserService.resetPassword(admin.getId(), next);
            log.info("Migrated system admin password from legacy default to configured policy");
        } catch (Exception e) {
            log.debug("Legacy admin password migration skipped: {}", e.getMessage());
        }
    }
}