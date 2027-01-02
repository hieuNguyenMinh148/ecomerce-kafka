package com.company.ecommerce.user.security;

import com.company.ecommerce.user.config.JwtProperties;
import com.company.ecommerce.user.entity.User;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

/** Issues short-lived RS256 access tokens carrying roles and permissions. */
@Service
public class JwtTokenService {

    public record IssuedToken(String value, String jti, Instant expiresAt) {
    }

    private final JwtEncoder encoder;
    private final JwtKeyService keys;
    private final JwtProperties properties;

    public JwtTokenService(JwtEncoder encoder, JwtKeyService keys, JwtProperties properties) {
        this.encoder = encoder;
        this.keys = keys;
        this.properties = properties;
    }

    public IssuedToken issue(User user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(properties.getAccessTokenTtl());
        String jti = UUID.randomUUID().toString();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.getIssuer())
                .subject(user.getId().toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .id(jti)
                .claim("email", user.getEmail())
                .claim("roles", user.roleNames().stream().sorted().toList())
                .claim("permissions", user.allPermissions().stream().sorted().toList())
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(keys.keyId()).build();

        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(token, jti, expiresAt);
    }
}
