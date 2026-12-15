package com.localllm.locie.auth;

import jakarta.validation.constraints.NotBlank;

public record SetupRequest(@NotBlank String username, @NotBlank String password) {
}
