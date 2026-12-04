package com.cloudvault.auth;

import com.cloudvault.auth.AuthDtos.*;
import com.cloudvault.common.ApiException;
import com.cloudvault.common.AppProperties;
import com.cloudvault.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {
    static final String COOKIE = "cv_refresh";
    private final AuthService service;
    private final AppProperties props;

    @PostMapping("/register")
    public AuthResponse register(@Valid @RequestBody RegisterRequest req, HttpServletRequest http, HttpServletResponse res) {
        return withCookie(service.register(req, http.getHeader("User-Agent"), http.getRemoteAddr()), res);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest http, HttpServletResponse res) {
        return withCookie(service.login(req, http.getHeader("User-Agent"), http.getRemoteAddr()), res);
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(@CookieValue(name = COOKIE, required = false) String token,
                                @RequestHeader(name = "X-CloudVault-Client", required = false) String client,
                                HttpServletResponse res) {
        if (client == null) throw new ApiException(HttpStatus.BAD_REQUEST, "CLIENT_HEADER_REQUIRED", "Missing client header");
        try {
            return withCookie(service.refresh(token), res);
        } catch (ApiException e) {
            clearCookie(res);
            throw e;
        }
    }

    @PostMapping("/logout")
    public void logout(@CookieValue(name = COOKIE, required = false) String token, HttpServletResponse res) {
        service.logout(token);
        clearCookie(res);
    }

    @PostMapping("/forgot-password")
    public Map<String, String> forgot(@Valid @RequestBody ForgotRequest req) {
        service.forgotPassword(req.email());
        return Map.of("message", "If an account exists for that email, a reset link has been sent.");
    }

    @PostMapping("/reset-password")
    public void reset(@Valid @RequestBody ResetRequest req) {
        service.resetPassword(req.token(), req.password());
    }

    @PostMapping("/switch-tenant")
    public Map<String, Object> switchTenant(@RequestBody SwitchTenantRequest req) {
        return service.switchTenant(CurrentUser.get(), req.tenantId());
    }

    private AuthResponse withCookie(IssuedTokens tokens, HttpServletResponse res) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE, tokens.refreshToken())
                .httpOnly(true)
                .secure(!props.isDev())
                .sameSite(props.isDev() ? "Strict" : "None")
                .path("/api/v1/auth")
                .maxAge(Duration.ofDays(props.jwt().refreshTtlDays()))
                .build();
        res.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return tokens.response();
    }

    private void clearCookie(HttpServletResponse res) {
        res.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, "").httpOnly(true).secure(!props.isDev())
                .sameSite(props.isDev() ? "Strict" : "None").path("/api/v1/auth").maxAge(0).build().toString());
    }
}
