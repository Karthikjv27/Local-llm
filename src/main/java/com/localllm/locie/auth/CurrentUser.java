package com.localllm.locie.auth;

import java.util.UUID;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Reads the signed-in account from the security context. Only protected endpoints call this. */
@Component
public class CurrentUser {

    private final UserRepository users;

    public CurrentUser(UserRepository users) {
        this.users = users;
    }

    public String username() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new IllegalStateException("No user is signed in");
        }
        return authentication.getName();
    }

    public UUID id() {
        String username = username();
        return users.findByUsername(username)
                .map(User::getId)
                .orElseThrow(() -> new IllegalStateException("Signed-in account no longer exists"));
    }
}
