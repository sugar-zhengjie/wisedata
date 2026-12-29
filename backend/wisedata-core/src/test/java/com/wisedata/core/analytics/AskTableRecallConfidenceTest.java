package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AskEvidencePack;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AskTableRecallConfidenceTest {

    @Test
    void lowConfidenceWhenTopScoresClose() {
        var tables = List.of(
                AskEvidencePack.TableRef.builder().datasetId(1L).recallScore(0.10).build(),
                AskEvidencePack.TableRef.builder().datasetId(2L).recallScore(0.095).build());
        assertThat(AskTableRecallConfidence.isLowConfidence(tables, 0.18)).isTrue();
    }

    @Test
    void highConfidenceWhenGapLarge() {
        var tables = List.of(
                AskEvidencePack.TableRef.builder().datasetId(1L).recallScore(0.10).build(),
                AskEvidencePack.TableRef.builder().datasetId(2L).recallScore(0.04).build());
        assertThat(AskTableRecallConfidence.isLowConfidence(tables, 0.18)).isFalse();
    }
}