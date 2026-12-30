package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.analytics.dto.AskIntent;
import com.wisedata.core.analytics.dto.AskPlanAttempt;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.model.AiModelRegistry;
import com.wisedata.core.warehouse.WarehouseDatasetService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AskPlanServiceTest {

    @Mock
    AnalyticsProperties analyticsProperties;
    @Mock
    AiModelRegistry aiModelRegistry;
    @Mock
    AskPlanJsonParser askPlanJsonParser;
    @Mock
    WarehouseDatasetService warehouseDatasetService;
    @Mock
    AskLlmCallSupport askLlmCallSupport;

    @InjectMocks
    AskPlanService askPlanService;

    @Test
    void skipsWhenAskPlanLlmDisabled() {
        when(analyticsProperties.isAskPlanLlm()).thenReturn(false);
        AskPlanAttempt out = askPlanService.plan(
                AskIntent.analyticsDefault("test"),
                AskEvidencePack.empty("test"),
                null,
                null);
        assertThat(out.query()).isEmpty();
        assertThat(out.status()).isEqualTo(AskPlanAttempt.Status.SKIPPED_DISABLED);
    }

    @Test
    void returnsSkippedWhenLlmDisabled() {
        when(analyticsProperties.isAskPlanLlm()).thenReturn(false);
        assertThat(askPlanService.plan(AskIntent.analyticsDefault("q"), AskEvidencePack.empty("q"), null, null).status())
                .isEqualTo(AskPlanAttempt.Status.SKIPPED_DISABLED);
    }
}