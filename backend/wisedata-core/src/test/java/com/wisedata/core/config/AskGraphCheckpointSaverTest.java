package com.wisedata.core.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AskGraphCheckpointSaverTest {

    @Test
    void parsesModes() {
        assertThat(AskGraphCheckpointSaver.fromYaml("slot_only")).isEqualTo(AskGraphCheckpointSaver.SLOT_ONLY);
        assertThat(AskGraphCheckpointSaver.fromYaml("memory").registersGraphSaver()).isTrue();
        assertThat(AskGraphCheckpointSaver.fromYaml("off").clarifyingInterruptEnabled()).isFalse();
        assertThat(AskGraphCheckpointSaver.SLOT_ONLY.clarifyingInterruptEnabled()).isTrue();
        assertThat(AskGraphCheckpointSaver.SLOT_ONLY.registersGraphSaver()).isFalse();
    }
}