package com.cloudvault.security;

import com.cloudvault.common.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {
    private final SecretKey key;
    private final AppProperties props;

    public JwtService(AppProperties props) {
        this.props = props;
        byte[] secret = props.jwt().secret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) throw new IllegalStateException("JWT_SECRET must be at least 32 bytes");
        if (!props.isDev() && props.jwt().secret().startsWith("dev-only")) {
            throw new IllegalStateException("Refusing to start: set JWT_SECRET for non-dev environments");
        }
        this.key = Keys.hmacShaKeyFor(secret);
    }

    public long accessTtlSeconds() {
        return props.jwt().accessTtlMinutes() * 60L;
    }

    public String issueAccessToken(UUID userId, UUID tenantId, UUID sessionId) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userId.toString())
                .claim("tid", tenantId.toString())
                .claim("sid", sessionId.toString())
                .issuer("cloudvault")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(accessTtlSeconds())))
                .signWith(key)
                .compact();
    }

    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).requireIssuer("cloudvault").build().parseSignedClaims(token).getPayload();
    }
}
