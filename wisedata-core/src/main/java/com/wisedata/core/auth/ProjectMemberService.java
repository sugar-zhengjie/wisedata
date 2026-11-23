package com.wisedata.core.auth;

import com.wisedata.common.auth.ProjectRole;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.entity.PlatformProjectMember;
import com.wisedata.core.mapper.PlatformProjectMemberMapper;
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

    @Transactional
    public PlatformProjectMember addOrUpdate(long projectId, long userId, ProjectRole role) {
        PlatformProjectMember existing = memberMapper.selectOne(new LambdaQueryWrapper<PlatformProjectMember>()
                .eq(PlatformProjectMember::getProjectId, projectId)
                .eq(PlatformProjectMember::getUserId, userId));
        if (existing != null) {
            existing.setRoleCode(role.name());
            existing.setEnabled(true);
            existing.setUpdatedAt(LocalDateTime.now());
            memberMapper.updateById(existing);
            return existing;
        }
        PlatformProjectMember m = new PlatformProjectMember();
        m.setProjectId(projectId);
        m.setUserId(userId);
        m.setRoleCode(role.name());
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
}