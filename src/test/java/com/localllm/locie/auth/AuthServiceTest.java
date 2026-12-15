package com.localllm.locie.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AuthServiceTest {

    @Test
    void usernamesAreTrimmedAndValidated() {
        assertThat(AuthService.validateUsername("  karthik.dev  ")).isEqualTo("karthik.dev");
        assertThatThrownBy(() -> AuthService.validateUsername("ab"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("3 to 32");
        assertThatThrownBy(() -> AuthService.validateUsername("bad name"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void passwordsMustBeWithinTheAllowedRange() {
        AuthService.validatePassword("12345678");
        assertThatThrownBy(() -> AuthService.validatePassword("1234567"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("8 to 128");
        assertThatThrownBy(() -> AuthService.validatePassword("x".repeat(129)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
