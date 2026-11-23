package com.wisedata.server.auth;

import com.wisedata.core.entity.PlatformUser;
import com.wisedata.server.config.SecurityProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class JwtTokenService {

    private final SecurityProperties securityProperties;

    public String issueToken(PlatformUser user) {
        Instant now = Instant.now();
        Instant exp = now.plus(securityProperties.getJwtExpireHours(), ChronoUnit.HOURS);
        return Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .claim("username", user.getUsername())
                .claim("platformAdmin", Boolean.TRUE.equals(user.getPlatformAdmin()))
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(signingKey())
                .compact();
    }

    public Optional<TokenUser> parse(String token) {
        if (!StringUtils.hasText(token)) {
            return Optional.empty();
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey())
                    .build()
                    .parseSignedClaims(token.trim())
                    .getPayload();
            Long userId = Long.parseLong(claims.getSubject());
            String username = claims.get("username", String.class);
            Boolean platformAdmin = claims.get("platformAdmin", Boolean.class);
            return Optional.of(new TokenUser(userId, username, Boolean.TRUE.equals(platformAdmin)));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private SecretKey signingKey() {
        byte[] keyBytes = securityProperties.getJwtSecret().getBytes(StandardCharsets.UTF_8);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public record TokenUser(Long userId, String username, boolean platformAdmin) {
    }
}