package com.cloudlabcopilot.diagnosis.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("API Key 掩码")
class SecretMaskerTest {

    @Test
    @DisplayName("20 位密钥只保留前 4 位")
    void masksLongSecret() {
        assertThat(SecretMasker.mask("abcdefghij1234567890")).isEqualTo("abcd****");
    }

    @Test
    @DisplayName("短于 8 位全部掩码")
    void masksShortSecret() {
        assertThat(SecretMasker.mask("abc")).isEqualTo("****");
    }

    @Test
    @DisplayName("空值与 null 安全")
    void handlesEmpty() {
        assertThat(SecretMasker.mask(null)).isEmpty();
        assertThat(SecretMasker.mask("")).isEmpty();
    }

    @Test
    @DisplayName("上游错误体摘要含长度且不含原文")
    void summarizeHidesOriginal() {
        String summary = SecretMasker.summarize("error-body-with-secret-value");
        assertThat(summary).contains("len=").contains("****");
        assertThat(summary).doesNotContain("secret-value");
    }
}
