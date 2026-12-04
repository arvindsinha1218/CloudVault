package com.cloudvault.auth;

import com.cloudvault.tenant.TenantDtos.TenantDto;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Map;
import java.util.UUID;

public final class AuthDtos {
    private AuthDtos() {}

    public static final String PASSWORD_RULE = "^(?=.*[A-Za-z])(?=.*\\d).{8,128}$";
    public static final String PASSWORD_MESSAGE = "Use at least 8 characters with letters and numbers";

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 320) String email,
            @NotBlank @Pattern(regexp = PASSWORD_RULE, message = PASSWORD_MESSAGE) String password,
            @NotBlank @Size(max = 200) String fullName,
            @NotBlank @Pattern(regexp = "PERSONAL|BUSINESS") String accountType,
            @Size(max = 200) String organizationName) {}

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password, String totpCode) {}

    public record ForgotRequest(@NotBlank @Email String email) {}

    public record ResetRequest(@NotBlank String token,
                               @NotBlank @Pattern(regexp = PASSWORD_RULE, message = PASSWORD_MESSAGE) String password) {}

    public record SwitchTenantRequest(UUID tenantId) {}

    public record MeDto(UUID id, String email, String fullName, String platformRole, boolean mfaEnabled,
                        Map<String, Object> notificationPrefs) {}

    public record AuthResponse(String accessToken, long expiresIn, MeDto user, TenantDto tenant) {}

    /** Internal: response plus the raw refresh token, which the controller puts in an HttpOnly cookie. */
    public record IssuedTokens(AuthResponse response, String refreshToken) {}
}
