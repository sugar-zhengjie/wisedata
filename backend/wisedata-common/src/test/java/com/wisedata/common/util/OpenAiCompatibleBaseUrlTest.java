package com.wisedata.common.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OpenAiCompatibleBaseUrlTest {

    @Test
    void stripsChatCompletionsSuffix() {
        assertThat(OpenAiCompatibleBaseUrl.normalize("https://api.example.com/v1/chat/completions"))
                .isEqualTo("https://api.example.com/v1");
    }

    @Test
    void stripsEmbeddingsSuffix() {
        assertThat(OpenAiCompatibleBaseUrl.normalize("https://api.example.com/v1/embeddings"))
                .isEqualTo("https://api.example.com/v1");
    }

    @Test
    void detectsMissingV1() {
        assertThat(OpenAiCompatibleBaseUrl.likelyMissingV1Suffix("https://gateway.example.com"))
                .isTrue();
        assertThat(OpenAiCompatibleBaseUrl.likelyMissingV1Suffix("https://api.openai.com/v1"))
                .isFalse();
    }

    @Test
    void appendsV1ForHostOnlyGateway() {
        assertThat(OpenAiCompatibleBaseUrl.normalize("https://llmgate.jxedc.com"))
                .isEqualTo("https://llmgate.jxedc.com/v1");
    }

    @Test
    void doesNotAppendV1WhenCustomPath() {
        assertThat(OpenAiCompatibleBaseUrl.normalize("https://gateway.example.com/openai/proxy"))
                .isEqualTo("https://gateway.example.com/openai/proxy");
    }
}