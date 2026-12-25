package com.wisedata.core.auth;

import com.wisedata.common.exception.BizException;
import com.wisedata.common.auth.SystemAdminAccount;
import com.wisedata.common.context.UserContextHolder;
import com.wisedata.core.entity.PlatformProjectMember;
import com.wisedata.core.entity.PlatformUser;
import com.wisedata.core.entity.SysUserRole;
import com.wisedata.core.mapper.PlatformProjectMemberMapper;
import com.wisedata.core.mapper.PlatformUserMapper;
import com.wisedata.core.mapper.SysUserRoleMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PlatformUserService {

    private final PlatformUserMapper userMapper;
    private final PlatformProjectMemberMapper projectMemberMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final PasswordEncoder passwordEncoder;

    public PlatformUser findByUsername(String username) {
        return userMapper.selectOne(new LambdaQueryWrapper<PlatformUser>()
                .eq(PlatformUser::getUsername, username));
    }

    public PlatformUser requireById(Long id) {
        PlatformUser user = userMapper.selectById(id);
        if (user == null) {
            throw new BizException("user not found: " + id);
        }
        return user;
    }

    public List<PlatformUser> listAll() {
        return userMapper.selectList(new LambdaQueryWrapper<PlatformUser>().orderByDesc(PlatformUser::getId));
    }

    public com.wisedata.common.web.PageResult<PlatformUser> page(com.wisedata.common.web.PageQuery query) {
        return com.wisedata.core.persistence.MapperPage.select(userMapper,
                new LambdaQueryWrapper<PlatformUser>().orderByDesc(PlatformUser::getId), query);
    }

    public PlatformUser authenticate(String username, String rawPassword) {
        if (!StringUtils.hasText(username) || !StringUtils.hasText(rawPassword)) {
            throw new BizException("username and password required");
        }
        PlatformUser user = findByUsername(username.trim());
        if (user == null || !Boolean.TRUE.equals(user.getEnabled())) {
            throw new BizException("invalid username or password");
        }
        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            throw new BizException("invalid username or password");
        }
        return user;
    }

    @Transactional
    public PlatformUser ensureAdminUser(String username, String rawPassword, String displayName) {
        PlatformUser existing = findByUsername(username);
        if (existing != null) {
            return existing;
        }
        PlatformUser user = new PlatformUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setDisplayName(displayName);
        user.setPlatformAdmin(true);
        user.setEnabled(true);
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.insert(user);
        return user;
    }

    @Transactional
    public PlatformUser createUser(String username, String rawPassword, String displayName, boolean platformAdmin) {
        if (findByUsername(username) != null) {
            throw new BizException("username already exists");
        }
        PlatformUser user = new PlatformUser();
        user.setUsername(username.trim());
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setDisplayName(StringUtils.hasText(displayName) ? displayName : username);
        user.setPlatformAdmin(platformAdmin);
        user.setEnabled(true);
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.insert(user);
        return user;
    }

    @Transactional
    public PlatformUser setEnabled(Long id, boolean enabled) {
        PlatformUser user = requireById(id);
        if (SystemAdminAccount.isSystemAdminUsername(user.getUsername())) {
            throw new BizException("system admin account cannot be disabled");
        }
        user.setEnabled(enabled);
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(user);
        return user;
    }

    @Transactional
    public void resetPassword(Long id, String rawPassword) {
        if (!StringUtils.hasText(rawPassword) || rawPassword.length() < 6) {
            throw new BizException("password must be at least 6 characters");
        }
        PlatformUser user = requireById(id);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(user);
    }

    public long countUsers() {
        return userMapper.selectCount(null);
    }

    @Transactional
    public PlatformUser updateUser(
            Long id,
            String displayName,
            Boolean platformAdmin,
            Boolean enabled,
            String newPassword) {
        PlatformUser user = requireById(id);
        boolean systemAdmin = SystemAdminAccount.isSystemAdminUsername(user.getUsername());
        if (systemAdmin) {
            if (StringUtils.hasText(displayName)) {
                user.setDisplayName(displayName.trim());
            }
            if (StringUtils.hasText(newPassword)) {
                if (newPassword.length() < 6) {
                    throw new BizException("password must be at least 6 characters");
                }
                user.setPasswordHash(passwordEncoder.encode(newPassword));
            }
            user.setPlatformAdmin(true);
            user.setEnabled(true);
            user.setUpdatedAt(LocalDateTime.now());
            userMapper.updateById(user);
            return user;
        }
        if (StringUtils.hasText(displayName)) {
            user.setDisplayName(displayName.trim());
        }
        if (platformAdmin != null) {
            assertNotLastPlatformAdmin(user, platformAdmin);
            user.setPlatformAdmin(platformAdmin);
        }
        if (enabled != null) {
            if (!enabled) {
                assertCanDisable(user);
            }
            user.setEnabled(enabled);
        }
        if (StringUtils.hasText(newPassword)) {
            if (newPassword.length() < 6) {
                throw new BizException("password must be at least 6 characters");
            }
            user.setPasswordHash(passwordEncoder.encode(newPassword));
        }
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(user);
        return user;
    }

    /**
     * 删除用户及其项目成员、IAM 角色授权；不删除业务数据中的历史 user_id 字段。
     */
    @Transactional
    public void deleteUser(Long id) {
        PlatformUser user = requireById(id);
        if (SystemAdminAccount.isSystemAdminUsername(user.getUsername())) {
            throw new BizException("system admin account cannot be deleted");
        }
        Long currentId = UserContextHolder.get() != null ? UserContextHolder.get().userId() : null;
        if (currentId != null && currentId.equals(id)) {
            throw new BizException("cannot delete current logged-in user");
        }
        if (Boolean.TRUE.equals(user.getPlatformAdmin())) {
            long adminCount = userMapper.selectCount(new LambdaQueryWrapper<PlatformUser>()
                    .eq(PlatformUser::getPlatformAdmin, true)
                    .eq(PlatformUser::getEnabled, true));
            if (adminCount <= 1) {
                throw new BizException("cannot delete the last platform admin");
            }
        }
        sysUserRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, id));
        projectMemberMapper.delete(new LambdaQueryWrapper<PlatformProjectMember>()
                .eq(PlatformProjectMember::getUserId, id));
        userMapper.deleteById(id);
    }

    private void assertNotLastPlatformAdmin(PlatformUser user, boolean nextPlatformAdmin) {
        if (Boolean.TRUE.equals(user.getPlatformAdmin()) && !nextPlatformAdmin) {
            long adminCount = userMapper.selectCount(new LambdaQueryWrapper<PlatformUser>()
                    .eq(PlatformUser::getPlatformAdmin, true)
                    .eq(PlatformUser::getEnabled, true));
            if (adminCount <= 1) {
                throw new BizException("cannot remove the last platform admin");
            }
        }
    }

    private void assertCanDisable(PlatformUser user) {
        if (Boolean.TRUE.equals(user.getPlatformAdmin())) {
            long adminCount = userMapper.selectCount(new LambdaQueryWrapper<PlatformUser>()
                    .eq(PlatformUser::getPlatformAdmin, true)
                    .eq(PlatformUser::getEnabled, true));
            if (adminCount <= 1) {
                throw new BizException("cannot disable the last platform admin");
            }
        }
        Long currentId = UserContextHolder.get() != null ? UserContextHolder.get().userId() : null;
        if (currentId != null && currentId.equals(user.getId())) {
            throw new BizException("cannot disable current logged-in user");
        }
    }
}