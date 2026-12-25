package com.wisedata.core.analytics;

import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.entity.DqCheckRun;
import com.wisedata.core.entity.DqMonitor;
import com.wisedata.core.mapper.DqCheckRunMapper;
import com.wisedata.core.mapper.DqMonitorMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnalyticsAskPreflightServiceTest {

    @Mock
    private DqMonitorMapper monitorMapper;
    @Mock
    private DqCheckRunMapper checkRunMapper;
    @Mock
    private AnalyticsProperties analyticsProperties;

    @InjectMocks
    private AnalyticsAskPreflightService service;

    @Test
    void blockWhenConfiguredAndLastRunFailed() {
        when(analyticsProperties.isDqBlockOnFailedCheck()).thenReturn(true);
        DqMonitor monitor = new DqMonitor();
        monitor.setId(1L);
        monitor.setName("m1");
        monitor.setEnabled(true);
        when(monitorMapper.selectList(any())).thenReturn(List.of(monitor));
        DqCheckRun run = new DqCheckRun();
        run.setStatus("FAILED");
        when(checkRunMapper.selectOne(any())).thenReturn(run);

        AnalyticsAskPreflightService.PreflightResult result = service.check(100L);
        assertThat(result.status()).isEqualTo("BLOCK");
    }
}