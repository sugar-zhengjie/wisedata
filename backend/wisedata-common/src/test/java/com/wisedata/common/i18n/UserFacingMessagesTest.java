package com.wisedata.common.i18n;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.UncheckedIOException;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class UserFacingMessagesTest {

    @AfterEach
    void tearDown() {
        RequestLocaleHolder.clear();
    }

    @Test
    void askWorkflowCheckpointErrorInChineseByDefault() {
        Throwable cause = new UncheckedIOException("Cannot encode checkpoint", new RuntimeException("root"));
        assertThat(UserFacingMessages.askWorkflowFailed(cause)).contains("状态保存");
    }

    @Test
    void internalServerErrorEnglishWhenLocaleEn() {
        RequestLocaleHolder.set(Locale.ENGLISH);
        assertThat(UserFacingMessages.internalServerError()).contains("Something went wrong");
    }
}