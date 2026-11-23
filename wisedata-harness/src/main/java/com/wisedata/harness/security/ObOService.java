package com.wisedata.harness.security;

import com.wisedata.common.exception.BizException;
import com.wisedata.core.config.HarnessProperties;
import com.wisedata.harness.persistence.HarnessSessionPrincipal;
import com.wisedata.harness.persistence.HarnessSessionPrincipalMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class ObOService {

    private final HarnessProperties harnessProperties;
    private final HarnessSessionPrincipalMapper principalMapper;

    public String resolvePrincipal(String sessionKey, String triggerBy) {
        String principal = triggerBy != null && !triggerBy.isBlank() ? triggerBy : "anonymous";
        if (sessionKey != null) {
            HarnessSessionPrincipal bound = principalMapper.selectOne(
                    new LambdaQueryWrapper<HarnessSessionPrincipal>().eq(HarnessSessionPrincipal::getSessionKey, sessionKey));
            if (bound != null) {
                principal = bound.getPrincipalId();
            } else {
                bindSession(sessionKey, principal, principal);
            }
        }
        return principal;
    }

    public void bindSession(String sessionKey, String principalId, String displayName) {
        HarnessSessionPrincipal p = new HarnessSessionPrincipal();
        p.setSessionKey(sessionKey);
        p.setPrincipalId(principalId);
        p.setDisplayName(displayName);
        p.setCreatedAt(LocalDateTime.now());
        try {
            principalMapper.insert(p);
        } catch (Exception ignored) {
        }
    }

    public void assertToolPrincipal(String sessionPrincipal, String contextPrincipal) {
        if (!harnessProperties.getSecurity().isOboEnforced()) {
            return;
        }
        if (contextPrincipal == null || sessionPrincipal == null) {
            return;
        }
        if (!sessionPrincipal.equals(contextPrincipal)) {
            throw new BizException("OBO principal mismatch");
        }
    }
}