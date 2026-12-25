package com.wisedata.core.project;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.web.MemoryPages;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.entity.PlatformProjectMember;
import com.wisedata.core.entity.SysUserRole;
import com.wisedata.core.mapper.PlatformProjectMemberMapper;
import com.wisedata.core.mapper.SysUserRoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class UserProjectAccessService {

    private final PlatformProjectService platformProjectService;
    private final PlatformProjectMemberMapper memberMapper;
    private final SysUserRoleMapper userRoleMapper;

    public List<PlatformProject> listAccessible(long userId, boolean platformAdmin) {
        if (platformAdmin) {
            return platformProjectService.listEnabled();
        }
        Set<Long> ids = collectAccessibleProjectIds(userId);
        if (ids.isEmpty()) {
            return List.of();
        }
        List<PlatformProject> all = platformProjectService.listEnabled();
        List<PlatformProject> out = new ArrayList<>();
        for (PlatformProject p : all) {
            if (ids.contains(p.getId())) {
                out.add(p);
            }
        }
        out.sort(Comparator.comparing(PlatformProject::getCode, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    public PageResult<PlatformProject> pageAccessible(long userId, boolean platformAdmin, PageQuery query) {
        return MemoryPages.slice(listAccessible(userId, platformAdmin), query);
    }

    public boolean canAccess(long userId, long projectId, boolean platformAdmin) {
        if (platformAdmin) {
            return true;
        }
        return collectAccessibleProjectIds(userId).contains(projectId);
    }

    private Set<Long> collectAccessibleProjectIds(long userId) {
        Set<Long> ids = new LinkedHashSet<>();
        for (PlatformProjectMember m : memberMapper.selectList(new LambdaQueryWrapper<PlatformProjectMember>()
                .eq(PlatformProjectMember::getUserId, userId)
                .eq(PlatformProjectMember::getEnabled, true))) {
            if (m.getProjectId() != null) {
                ids.add(m.getProjectId());
            }
        }
        for (SysUserRole ur : userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>()
                .eq(SysUserRole::getUserId, userId)
                .eq(SysUserRole::getEnabled, true)
                .isNotNull(SysUserRole::getProjectId))) {
            ids.add(ur.getProjectId());
        }
        return ids;
    }
}