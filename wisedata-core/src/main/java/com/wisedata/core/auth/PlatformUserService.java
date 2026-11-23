package com.wisedata.core.auth;

import com.wisedata.common.exception.BizException;
import com.wisedata.core.entity.PlatformUser;
import com.wisedata.core.mapper.PlatformUserMapper;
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
}