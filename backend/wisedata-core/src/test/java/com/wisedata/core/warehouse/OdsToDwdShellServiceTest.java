package com.wisedata.core.warehouse;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OdsToDwdShellServiceTest {

    @Test
    void defaultDwdCodeSuffix() {
        assertThat(OdsToDwdShellService.defaultDwdCode("adverse_events_raw")).isEqualTo("adverse_events_raw_dwd");
        assertThat(OdsToDwdShellService.defaultDwdCode("foo_dwd")).isEqualTo("foo_dwd");
    }
}