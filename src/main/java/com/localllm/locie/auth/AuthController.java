package com.localllm.locie.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    /** Open to everyone: tells the SPA whether to show setup, login or the workspace. */
    @GetMapping("/me")
    public AuthStatus me() {
        return auth.status();
    }

    @PostMapping("/setup")
    public AuthStatus setup(@Valid @RequestBody SetupRequest request,
                            HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        return auth.setup(request, httpRequest, httpResponse);
    }

    @PostMapping("/login")
    public AuthStatus login(@Valid @RequestBody LoginRequest request,
                            HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        return auth.login(request, httpRequest, httpResponse);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request) {
        auth.logout(request);
    }
}
