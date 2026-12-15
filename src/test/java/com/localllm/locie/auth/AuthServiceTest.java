package com.localllm.locie.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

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

    @Test
    void changePasswordChecksTheCurrentPasswordThenStoresTheNewHash() {
        UserRepository users = mock(UserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        CurrentUser currentUser = mock(CurrentUser.class);
        AuthService service = new AuthService(users, encoder, mock(AuthenticationManager.class), currentUser);
        User user = new User();
        user.setUsername("karthik");
        user.setPasswordHash("old-hash");
        when(currentUser.username()).thenReturn("karthik");
        when(users.findByUsername("karthik")).thenReturn(Optional.of(user));
        when(encoder.matches("old-password", "old-hash")).thenReturn(true);
        when(encoder.matches("wrong-password", "old-hash")).thenReturn(false);
        when(encoder.matches("new-password", "old-hash")).thenReturn(false);
        when(encoder.matches("old-password", "old-hash")).thenReturn(true);
        when(encoder.encode("new-password")).thenReturn("new-hash");

        assertThatThrownBy(() -> service.changePassword("wrong-password", "new-password"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("current password");
        assertThatThrownBy(() -> service.changePassword("old-password", "short"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("8 to 128");

        service.changePassword("old-password", "new-password");

        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        verify(users).saveAndFlush(user);
    }
}
