package com.company.ecommerce.common.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JwtAuthoritiesConverterTest {

    private final JwtAuthoritiesConverter converter = new JwtAuthoritiesConverter();

    private Jwt.Builder baseJwt() {
        return Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("user-1")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300));
    }

    @Test
    void mapsRolesWithPrefixAndPermissionsAsIs() {
        Jwt jwt = baseJwt()
                .claim("roles", List.of("ADMIN", "ROLE_CUSTOMER"))
                .claim("permissions", List.of("product:write"))
                .build();

        var token = converter.convert(jwt);

        assertThat(token.getName()).isEqualTo("user-1");
        assertThat(token.getAuthorities().stream().map(GrantedAuthority::getAuthority))
                .containsExactlyInAnyOrder("ROLE_ADMIN", "ROLE_CUSTOMER", "product:write");
    }

    @Test
    void missingClaimsProduceNoAuthorities() {
        Jwt jwt = baseJwt().claim("scope", "x").build();

        var token = converter.convert(jwt);

        assertThat(token.getAuthorities()).isEmpty();
    }
}
