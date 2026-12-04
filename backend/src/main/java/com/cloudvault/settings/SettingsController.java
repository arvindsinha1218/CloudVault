package com.cloudvault.settings;

import com.cloudvault.audit.AuditService;
import com.cloudvault.auth.AuthDtos;
import com.cloudvault.auth.AuthDtos.MeDto;
import com.cloudvault.auth.AuthService;
import com.cloudvault.common.ApiException;
import com.cloudvault.domain.DeviceSession;
import com.cloudvault.domain.SupportTicket;
import com.cloudvault.domain.User;
import com.cloudvault.notification.NotificationService;
import com.cloudvault.repo.DeviceSessionRepository;
import com.cloudvault.repo.NotificationRepository;
import com.cloudvault.repo.SupportTicketRepository;
import com.cloudvault.repo.UserRepository;
import com.cloudvault.security.AuthUser;
import com.cloudvault.security.CurrentUser;
import com.cloudvault.security.Totp;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/me")
@RequiredArgsConstructor
public class SettingsController {
    private static final Set<String> PREF_KEYS = Set.of("email", "shareActivity", "billing", "storageAlerts");

    private final UserRepository users;
    private final DeviceSessionRepository sessions;
    private final NotificationRepository notificationLogs;
    private final SupportTicketRepository tickets;
    private final AuthService authService;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final NotificationService notifications;

    public record ProfileRequest(@Size(max = 200) String fullName, Map<String, Boolean> notificationPrefs) {}

    public record PasswordRequest(@NotBlank String currentPassword,
                                  @NotBlank @Pattern(regexp = AuthDtos.PASSWORD_RULE, message = AuthDtos.PASSWORD_MESSAGE) String newPassword) {}

    public record CodeRequest(@NotBlank String code, String password) {}

    public record SessionDto(UUID id, String userAgent, String ipAddress, Instant createdAt, Instant lastUsedAt, boolean current) {}

    public record TicketRequest(@NotBlank @Size(max = 300) String subject, @NotBlank @Size(max = 5000) String message) {}

    @GetMapping
    public MeDto me() {
        return authService.me(user());
    }

    @PatchMapping
    @Transactional
    public MeDto update(@Valid @RequestBody ProfileRequest req) {
        User u = user();
        if (req.fullName() != null && !req.fullName().isBlank()) u.setFullName(req.fullName().strip());
        if (req.notificationPrefs() != null) {
            Map<String, Object> prefs = new HashMap<>(u.getNotificationPrefs());
            req.notificationPrefs().forEach((k, v) -> {
                if (PREF_KEYS.contains(k) && v != null) prefs.put(k, v);
            });
            u.setNotificationPrefs(prefs);
        }
        return authService.me(u);
    }

    @PostMapping("/password")
    @Transactional
    public void changePassword(@Valid @RequestBody PasswordRequest req) {
        AuthUser a = CurrentUser.get();
        User u = user();
        if (!encoder.matches(req.currentPassword(), u.getPasswordHash())) {
            throw ApiException.badRequest("INVALID_PASSWORD", "Current password is incorrect");
        }
        u.setPasswordHash(encoder.encode(req.newPassword()));
        authService.revokeAllSessions(u.getId(), a.sessionId());
        audit.record(a.tenantId(), u.getId(), "PASSWORD_CHANGED", "USER", u.getId(), null);
        notifications.notify(u, "security", "Your CloudVault password was changed",
                "Your password was changed and your other devices were signed out.");
    }

    @PostMapping("/mfa/setup")
    @Transactional
    public Map<String, String> mfaSetup() {
        User u = user();
        if (u.isMfaEnabled()) throw ApiException.conflict("MFA_ALREADY_ENABLED", "Two-step verification is already on");
        String secret = Totp.newSecret();
        u.setMfaSecret(secret);
        return Map.of("secret", secret, "otpauthUrl", Totp.otpauthUrl(secret, u.getEmail()));
    }

    @PostMapping("/mfa/enable")
    @Transactional
    public MeDto mfaEnable(@Valid @RequestBody CodeRequest req) {
        User u = user();
        if (u.getMfaSecret() == null) throw ApiException.badRequest("MFA_NOT_SETUP", "Start setup first");
        if (!Totp.verify(u.getMfaSecret(), req.code().strip())) {
            throw ApiException.badRequest("MFA_INVALID", "That code is not valid. Check your device clock and try again.");
        }
        u.setMfaEnabled(true);
        audit.record(CurrentUser.get().tenantId(), u.getId(), "MFA_ENABLED", "USER", u.getId(), null);
        notifications.notify(u, "security", "Two-step verification enabled", "Two-step verification is now on for your account.");
        return authService.me(u);
    }

    @PostMapping("/mfa/disable")
    @Transactional
    public MeDto mfaDisable(@Valid @RequestBody CodeRequest req) {
        User u = user();
        if (req.password() == null || !encoder.matches(req.password(), u.getPasswordHash())) {
            throw ApiException.badRequest("INVALID_PASSWORD", "Password is incorrect");
        }
        if (!Totp.verify(u.getMfaSecret(), req.code().strip())) {
            throw ApiException.badRequest("MFA_INVALID", "That code is not valid");
        }
        u.setMfaEnabled(false);
        u.setMfaSecret(null);
        audit.record(CurrentUser.get().tenantId(), u.getId(), "MFA_DISABLED", "USER", u.getId(), null);
        notifications.notify(u, "security", "Two-step verification disabled",
                "Two-step verification was turned off. If this wasn't you, reset your password now.");
        return authService.me(u);
    }

    @GetMapping("/sessions")
    public List<SessionDto> sessions() {
        AuthUser a = CurrentUser.get();
        return sessions.findByUserIdAndRevokedAtIsNullOrderByLastUsedAtDesc(a.userId()).stream()
                .filter(s -> s.getExpiresAt().isAfter(Instant.now()))
                .map(s -> new SessionDto(s.getId(), s.getUserAgent(), s.getIpAddress(), s.getCreatedAt(),
                        s.getLastUsedAt(), s.getId().equals(a.sessionId())))
                .toList();
    }

    @DeleteMapping("/sessions/{id}")
    @Transactional
    public void revokeSession(@PathVariable UUID id) {
        AuthUser a = CurrentUser.get();
        DeviceSession s = sessions.findById(id).filter(x -> x.getUserId().equals(a.userId()))
                .orElseThrow(() -> ApiException.notFound("Session"));
        s.setRevokedAt(Instant.now());
        audit.record(a.tenantId(), a.userId(), "SESSION_REVOKED", "SESSION", id, s.getUserAgent());
    }

    @GetMapping("/notifications")
    public List<Map<String, Object>> notifications() {
        return notificationLogs.findTop30ByUserIdOrderByCreatedAtDesc(CurrentUser.get().userId()).stream()
                .map(n -> Map.<String, Object>of("id", n.getId(), "subject", n.getSubject(), "body", n.getBody(),
                        "createdAt", n.getCreatedAt()))
                .toList();
    }

    @PostMapping("/support")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createTicket(@Valid @RequestBody TicketRequest req) {
        AuthUser a = CurrentUser.get();
        SupportTicket t = new SupportTicket();
        t.setTenantId(a.tenantId());
        t.setUserId(a.userId());
        t.setSubject(req.subject());
        t.setMessage(req.message());
        tickets.save(t);
        return Map.of("id", t.getId(), "status", t.getStatus());
    }

    @GetMapping("/support")
    public List<SupportTicket> myTickets() {
        return tickets.findByUserIdOrderByCreatedAtDesc(CurrentUser.get().userId());
    }

    private User user() {
        return users.findById(CurrentUser.get().userId()).orElseThrow();
    }
}
