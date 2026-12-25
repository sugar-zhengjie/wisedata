package com.wisedata.harness.bi;

import com.wisedata.common.bi.BiChartAutoSaveGate;
import com.wisedata.common.exception.BizException;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@RequiredArgsConstructor
public class HarnessBiChartAutoSaveGate implements BiChartAutoSaveGate {

    public static final String SLOT_CHART_DISMISSED = "biChartDismissed";

    private final HarnessSessionService harnessSessionService;

    @Override
    public boolean allowPersist(String sessionKey) {
        if (!StringUtils.hasText(sessionKey)) {
            return true;
        }
        try {
            Object dismissed = harnessSessionService.findSlotsOrEmpty(sessionKey).get(SLOT_CHART_DISMISSED);
            return !Boolean.TRUE.equals(dismissed);
        } catch (BizException ex) {
            return false;
        }
    }
}