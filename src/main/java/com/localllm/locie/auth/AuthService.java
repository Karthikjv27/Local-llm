package com.localllm.locie.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * First-run setup, login and logout for the single local account.
 *
 * <p>Signing in always starts a fresh session: the old session is invalidated before the new
 * security context is stored, which prevents session fixation.
 */
@Service
public class AuthService {

    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9._-]{3,32}$");
    private static final int MIN_PASSWORD = 8;
    private static final int MAX_PASSWORD = 128;
    private static final String BAD_CREDENTIALS = "Wrong username or password";

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final AuthenticationManager authenticationManager;
    private final CurrentUser currentUser;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();

    public AuthService(UserRepository users, PasswordEncoder encoder, AuthenticationManager authenticationManager,
                       CurrentUser currentUser) {
        this.users = users;
        this.encoder = encoder;
        this.authenticationManager = authenticationManager;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public AuthStatus status() {
        String username = signedInUsername();
        return new AuthStatus(username != null, users.count() == 0, username);
    }

    /** Creates the one local account and signs it in. Refused once an account exists. */
    @Transactional
    public AuthStatus setup(SetupRequest request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        if (users.count() > 0) {
            throw new IllegalArgumentException("Setup has already been completed");
        }
        String username = validateUsername(request.username());
        validatePassword(request.password());

        User user = new User();
        user.setUsername(username);
        user.setPasswordHash(encoder.encode(request.password()));
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new IllegalArgumentException("Setup has already been completed");
        }

        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(username, request.password()));
        signIn(authentication, httpRequest, httpResponse);
        return new AuthStatus(true, false, username);
    }

    public AuthStatus login(LoginRequest request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(request.username(), request.password()));
        } catch (AuthenticationException ex) {
            throw new IllegalArgumentException(BAD_CREDENTIALS);
        }
        signIn(authentication, httpRequest, httpResponse);
        return new AuthStatus(true, false, authentication.getName());
    }

    /** Changes the signed-in account's password after checking the current one. */
    @Transactional
    public void changePassword(String currentPassword, String nextPassword) {
        User user = users.findByUsername(currentUser.username())
                .orElseThrow(() -> new IllegalArgumentException("This account no longer exists"));
        if (currentPassword == null || !encoder.matches(currentPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("The current password is wrong");
        }
        validatePassword(nextPassword);
        if (encoder.matches(nextPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("The new password must be different from the current one");
        }
        user.setPasswordHash(encoder.encode(nextPassword));
        users.saveAndFlush(user);
    }

    public void logout(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    static String validateUsername(String username) {
        String trimmed = username == null ? "" : username.strip();
        if (!USERNAME.matcher(trimmed).matches()) {
            throw new IllegalArgumentException(
                    "Username must be 3 to 32 characters: letters, digits, dot, dash or underscore");
        }
        return trimmed;
    }

    static void validatePassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD || password.length() > MAX_PASSWORD) {
            throw new IllegalArgumentException(
                    "Password must be " + MIN_PASSWORD + " to " + MAX_PASSWORD + " characters");
        }
    }

    private void signIn(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        HttpSession existing = request.getSession(false);
        if (existing != null) {
            existing.invalidate();
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
    }

    private static String signedInUsername() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getPrincipal())) {
            return null;
        }
        return authentication.getName();
    }
}
