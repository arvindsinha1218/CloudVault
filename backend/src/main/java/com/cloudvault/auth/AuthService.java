package com.cloudvault.auth;

import com.cloudvault.audit.AuditService;
import com.cloudvault.auth.AuthDtos.*;
import com.cloudvault.common.ApiException;
import com.cloudvault.common.AppProperties;
import com.cloudvault.common.Crypto;
import com.cloudvault.domain.*;
import com.cloudvault.notification.NotificationService;
import com.cloudvault.repo.*;
import com.cloudvault.security.AuthUser;
import com.cloudvault.security.JwtService;
import com.cloudvault.security.Totp;
import com.cloudvault.tenant.TenantService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {
    private static final String DUMMY_HASH = "$2a$12$C6UzMDM.H6dfI/f/IKcEeO5x8xQzO0bXvCw4kVYJ0d0B1qVZ6Hn2a";

    private final UserRepository users;
    private final MemberRepository members;
    private final TenantRepository tenants;
    private final DeviceSessionRepository sessions;
    private final PasswordResetRepository resets;
    private final TenantService tenantService;
    private final JwtService jwt;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final NotificationService notifications;
    private final AppProperties props;

    @Transactional
    public IssuedTokens register(RegisterRequest req, String userAgent, String ip) {
        String email = req.email().strip().toLowerCase();
        if (users.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("EMAIL_IN_USE", "An account with this email already exists");
        }
        boolean business = "BUSINESS".equals(req.accountType());
        if (business && (req.organizationName() == null || req.organizationName().isBlank())) {
            throw ApiException.badRequest("ORGANIZATION_REQUIRED", "Organisation name is required for business accounts");
        }
        User u = new User();
        u.setEmail(email);
        u.setFullName(req.fullName().strip());
        u.setPasswordHash(encoder.encode(req.password()));
        users.save(u);
        String tenantName = business ? req.organizationName() : req.fullName().strip() + "'s Drive";
        Tenant t = tenantService.createTenant(tenantName, req.accountType(), u);
        u.setDefaultTenantId(t.getId());
        audit.record(t.getId(), u.getId(), "USER_REGISTERED", "USER", u.getId(), null);
        return issue(u, t.getId(), userAgent, ip);
    }

    @Transactional
    public IssuedTokens login(LoginRequest req, String userAgent, String ip) {
        User u = users.findByEmailIgnoreCase(req.email().strip()).orElse(null);
        if (u == null) {
            encoder.matches(req.password(), DUMMY_HASH);   // equalise timing for unknown accounts
            throw invalidCredentials();
        }
        if (!encoder.matches(req.password(), u.getPasswordHash())) {
            audit.record(u.getDefaultTenantId(), u.getId(), "LOGIN_FAILED", "USER", u.getId(), null);
            throw invalidCredentials();
        }
        if (!"ACTIVE".equals(u.getStatus())) {
            throw ApiException.forbidden("This account is disabled");
        }
        if (u.isMfaEnabled()) {
            if (req.totpCode() == null || req.totpCode().isBlank()) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "MFA_REQUIRED", "Enter the 6-digit code from your authenticator app");
            }
            if (!Totp.verify(u.getMfaSecret(), req.totpCode().strip())) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "MFA_INVALID", "That code is not valid. Try again.");
            }
        }
        UUID tenantId = resolveTenant(u);
        audit.record(tenantId, u.getId(), "LOGIN", "USER", u.getId(), userAgent);
        return issue(u, tenantId, userAgent, ip);
    }

    @Transactional
    public IssuedTokens refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "REFRESH_INVALID", "Please sign in");
        }
        DeviceSession s = sessions.findByRefreshTokenHash(Crypto.sha256Hex(refreshToken))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "REFRESH_INVALID", "Please sign in"));
        if (s.getRevokedAt() != null || s.getExpiresAt().isBefore(Instant.now())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "REFRESH_INVALID", "Please sign in");
        }
        User u = users.findById(s.getUserId()).orElseThrow();
        if (!"ACTIVE".equals(u.getStatus())) throw ApiException.forbidden("This account is disabled");
        // Rotate: every refresh invalidates the previous token.
        String newToken = Crypto.randomToken();
        s.setRefreshTokenHash(Crypto.sha256Hex(newToken));
        s.setLastUsedAt(Instant.now());
        UUID tenantId = resolveTenant(u);
        return new IssuedTokens(response(u, tenantId, s.getId()), newToken);
    }

    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken == null) return;
        sessions.findByRefreshTokenHash(Crypto.sha256Hex(refreshToken)).ifPresent(s -> s.setRevokedAt(Instant.now()));
    }

    @Transactional
    public Map<String, Object> switchTenant(AuthUser current, UUID tenantId) {
        TenantMember m = members.findByTenantIdAndUserId(tenantId, current.userId())
                .filter(x -> "ACTIVE".equals(x.getStatus()))
                .orElseThrow(() -> ApiException.forbidden("You are not a member of that workspace"));
        User u = users.findById(current.userId()).orElseThrow();
        u.setDefaultTenantId(m.getTenantId());
        AuthResponse r = response(u, tenantId, current.sessionId());
        return Map.of("accessToken", r.accessToken(), "expiresIn", r.expiresIn(), "user", r.user(), "tenant", r.tenant());
    }

    @Transactional
    public void forgotPassword(String email) {
        users.findByEmailIgnoreCase(email.strip()).ifPresent(u -> {
            String token = Crypto.randomToken();
            PasswordResetToken t = new PasswordResetToken();
            t.setUserId(u.getId());
            t.setTokenHash(Crypto.sha256Hex(token));
            t.setExpiresAt(Instant.now().plus(Duration.ofHours(1)));
            resets.save(t);
            notifications.notify(u, "security", "Reset your CloudVault password",
                    "Use this link within 1 hour to reset your password: "
                            + props.publicWebUrl() + "/reset-password?token=" + token
                            + "\nIf you didn't ask for this, you can ignore this email.");
        });
    }

    @Transactional
    public void resetPassword(String token, String newPassword) {
        PasswordResetToken t = resets.findByTokenHash(Crypto.sha256Hex(token))
                .filter(x -> x.getUsedAt() == null && x.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> ApiException.badRequest("RESET_TOKEN_INVALID", "This reset link is invalid or has expired"));
        User u = users.findById(t.getUserId()).orElseThrow();
        u.setPasswordHash(encoder.encode(newPassword));
        t.setUsedAt(Instant.now());
        revokeAllSessions(u.getId(), null);
        audit.record(u.getDefaultTenantId(), u.getId(), "PASSWORD_RESET", "USER", u.getId(), null);
        notifications.notify(u, "security", "Your CloudVault password was changed",
                "Your password was reset and all devices were signed out. If this wasn't you, contact support immediately.");
    }

    public void revokeAllSessions(UUID userId, UUID exceptSessionId) {
        sessions.findByUserIdAndRevokedAtIsNullOrderByLastUsedAtDesc(userId).stream()
                .filter(s -> !s.getId().equals(exceptSessionId))
                .forEach(s -> s.setRevokedAt(Instant.now()));
    }

    public MeDto me(User u) {
        return new MeDto(u.getId(), u.getEmail(), u.getFullName(), u.getPlatformRole(), u.isMfaEnabled(), u.getNotificationPrefs());
    }

    private UUID resolveTenant(User u) {
        if (u.getDefaultTenantId() != null && members.findByTenantIdAndUserId(u.getDefaultTenantId(), u.getId())
                .filter(m -> "ACTIVE".equals(m.getStatus())).isPresent()) {
            return u.getDefaultTenantId();
        }
        UUID first = members.findByUserIdAndStatus(u.getId(), "ACTIVE").stream().findFirst()
                .map(TenantMember::getTenantId)
                .orElseThrow(() -> ApiException.forbidden("Your account has no active workspace"));
        u.setDefaultTenantId(first);
        return first;
    }

    private IssuedTokens issue(User u, UUID tenantId, String userAgent, String ip) {
        String refresh = Crypto.randomToken();
        DeviceSession s = new DeviceSession();
        s.setUserId(u.getId());
        s.setRefreshTokenHash(Crypto.sha256Hex(refresh));
        s.setUserAgent(userAgent == null ? null : userAgent.length() > 500 ? userAgent.substring(0, 500) : userAgent);
        s.setIpAddress(ip);
        s.setExpiresAt(Instant.now().plus(Duration.ofDays(props.jwt().refreshTtlDays())));
        sessions.save(s);
        return new IssuedTokens(response(u, tenantId, s.getId()), refresh);
    }

    private AuthResponse response(User u, UUID tenantId, UUID sessionId) {
        TenantMember m = members.findByTenantIdAndUserId(tenantId, u.getId()).orElseThrow();
        Tenant t = tenants.findById(tenantId).orElseThrow();
        return new AuthResponse(jwt.issueAccessToken(u.getId(), tenantId, sessionId), jwt.accessTtlSeconds(),
                me(u), tenantService.toDto(t, m.getRole()));
    }

    private ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Email or password is incorrect");
    }
}
