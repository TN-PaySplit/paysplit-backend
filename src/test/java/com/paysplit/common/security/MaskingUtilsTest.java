package com.paysplit.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MaskingUtilsTest {

    @Test
    void masksIdentifiersLeavingLastFourCharacters() {
        assertThat(MaskingUtils.maskIdentifier("0123456789")).isEqualTo("******6789");
        assertThat(MaskingUtils.maskIdentifier("22222222222")).isEqualTo("*******2222");
        assertThat(MaskingUtils.maskIdentifier("1234")).isEqualTo("****");
        assertThat(MaskingUtils.maskIdentifier(null)).isEqualTo("****");
    }

    @Test
    void masksEmailsSafely() {
        assertThat(MaskingUtils.maskEmail("ada@paysplit.ng")).isEqualTo("a***a@paysplit.ng");
        assertThat(MaskingUtils.maskEmail("a@b.com")).isEqualTo("***@b.com");
        assertThat(MaskingUtils.maskEmail(null)).isEqualTo("****");
    }
}
