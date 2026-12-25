package com.wisedata.core.auth;

import com.wisedata.common.auth.ProjectRole;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.entity.PlatformProjectMember;
import com.wisedata.core.entity.SysRole;
import com.wisedata.core.mapper.PlatformProjectMemberMapper;
import com.wisedata.core.mapper.SysRoleMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ProjectMemberService {

    private final PlatformProjectMemberMapper memberMapper;
    private final SysRoleMapper roleMapper;

    public PlatformProjectMember findMember(long projectId, long userId) {
        return memberMapper.selectOne(new LambdaQueryWrapper<PlatformProjectMember>()
                .eq(PlatformProjectMember::getProjectId, projectId)
                .eq(PlatformProjectMember::getUserId, userId)
                .eq(PlatformProjectMember::getEnabled, true));
    }

    public List<PlatformProjectMember> listByProject(long projectId) {
        return memberMapper.selectList(new LambdaQueryWrapper<PlatformProjectMember>()
                .eq(PlatformProjectMember::getProjectId, projectId)
                .orderByDesc(PlatformProjectMember::getId));
    }

    public PageResult<PlatformProjectMember> pageByProject(long projectId, PageQuery query) {
        return MapperPage.select(memberMapper, new LambdaQueryWrapper<PlatformProjectMember>()
                .eq(PlatformProjectMember::getProjectId, projectId)
                .orderByDesc(PlatformProjectMember::getId), query);
    }

    @Transactional
    public PlatformProjectMember addOrUpdate(long projectId, long userId, ProjectRole role) {
        return addOrUpdateRoleCode(projectId, userId, role.name());
    }

    @Transactional
    public PlatformProjectMember addOrUpdateRoleCode(long projectId, long userId, String roleCode) {
        String code = roleCode == null ? ProjectRole.VIEWER.name() : roleCode.trim().toUpperCase();
        assertProjectRoleCode(code);
        PlatformProjectMember existing = memberMapper.selectOne(new LambdaQueryWrapper<PlatformProjectMember>()
                .eq(PlatformProjectMember::getProjectId, projectId)
                .eq(PlatformProjectMember::getUserId, userId));
        if (existing != null) {
            existing.setRoleCode(code);
            existing.setEnabled(true);
            existing.setUpdatedAt(LocalDateTime.now());
            memberMapper.updateById(existing);
            return existing;
        }
        PlatformProjectMember m = new PlatformProjectMember();
        m.setProjectId(projectId);
        m.setUserId(userId);
        m.setRoleCode(code);
        m.setEnabled(true);
        m.setCreatedAt(LocalDateTime.now());
        m.setUpdatedAt(LocalDateTime.now());
        memberMapper.insert(m);
        return m;
    }

    @Transactional
    public void remove(long projectId, long userId) {
        PlatformProjectMember m = memberMapper.selectOne(new LambdaQueryWrapper<PlatformProjectMember>()
                .eq(PlatformProjectMember::getProjectId, projectId)
                .eq(PlatformProjectMember::getUserId, userId));
        if (m == null) {
            throw new BizException("project member not found");
        }
        memberMapper.deleteById(m.getId());
    }

    private void assertProjectRoleCode(String code) {
        try {
            ProjectRole.from(code);
            return;
        } catch (Exception ignored) {
            // custom role
        }
        SysRole role = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getCode, code)
                .eq(SysRole::getEnabled, true));
        if (role == null || !"PROJECT".equalsIgnoreCase(role.getRoleScope())) {
            throw new BizException("unknown project role: " + code);
        }
    }
}