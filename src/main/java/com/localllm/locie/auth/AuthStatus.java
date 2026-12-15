package com.localllm.locie.auth;

/** What the client needs to decide between setup, login and the workspace. */
public record AuthStatus(boolean authenticated, boolean setupRequired, String username) {
}
