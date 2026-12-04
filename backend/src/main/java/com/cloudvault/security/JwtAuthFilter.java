package com.cloudvault.security;

import com.cloudvault.common.GlobalExceptionHandler;
import com.cloudvault.domain.DeviceSession;
import com.cloudvault.domain.Tenant;
import com.cloudvault.domain.TenantMember;
import com.cloudvault.domain.User;
import com.cloudvault.repo.DeviceSessionRepository;
import com.cloudvault.repo.MemberRepository;
import com.cloudvault.repo.TenantRepository;
import com.cloudvault.repo.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {
    private final JwtService jwtService;
    private final UserRepository users;
    private final MemberRepository members;
    private final TenantRepository tenants;
    private final DeviceSessionRepository sessions;
    private final ObjectMapper mapper;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String header = req.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            chain.doFilter(req, res);
            return;
        }
        Claims claims;
        try {
            claims = jwtService.parse(header.substring(7));
        } catch (JwtException | IllegalArgumentException e) {
            reject(res, 401, "TOKEN_INVALID", "Session expired. Please sign in again.");
            return;
        }
        UUID userId = UUID.fromString(claims.getSubject());
        UUID tenantId = UUID.fromString(claims.get("tid", String.class));
        UUID sessionId = UUID.fromString(claims.get("sid", String.class));

        Optional<DeviceSession> session = sessions.findById(sessionId);
        if (session.isEmpty() || session.get().getRevokedAt() != null || session.get().getExpiresAt().isBefore(Instant.now())
                || !session.get().getUserId().equals(userId)) {
            reject(res, 401, "SESSION_REVOKED", "This session was signed out. Please sign in again.");
            return;
        }
        Optional<User> user = users.findById(userId);
        if (user.isEmpty() || !"ACTIVE".equals(user.get().getStatus())) {
            reject(res, 401, "ACCOUNT_DISABLED", "Account is not active");
            return;
        }
        // Tenant context is re-validated against membership on every request.
        Optional<TenantMember> member = members.findByTenantIdAndUserId(tenantId, userId)
                .filter(m -> "ACTIVE".equals(m.getStatus()));
        if (member.isEmpty()) {
            reject(res, 403, "TENANT_ACCESS_REVOKED", "You no longer have access to this workspace");
            return;
        }
        Tenant tenant = tenants.findById(tenantId).orElseThrow();
        if (!"ACTIVE".equals(tenant.getStatus())) {
            reject(res, 403, "TENANT_SUSPENDED", "This workspace is suspended. Contact support.");
            return;
        }
        AuthUser principal = new AuthUser(userId, tenantId, user.get().getEmail(), member.get().getRole(),
                user.get().getPlatformRole(), sessionId);
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_USER"));
        if (principal.isPlatformAdmin()) authorities.add(new SimpleGrantedAuthority("ROLE_ADMIN"));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, authorities));
        chain.doFilter(req, res);
    }

    private void reject(HttpServletResponse res, int status, String code, String message) throws IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(res.getOutputStream(), GlobalExceptionHandler.envelope(code, message, null));
    }
}
