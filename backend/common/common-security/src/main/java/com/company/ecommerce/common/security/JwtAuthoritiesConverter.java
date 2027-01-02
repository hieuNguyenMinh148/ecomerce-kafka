package com.company.ecommerce.common.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Maps JWT claims to Spring authorities:
 * <ul>
 *   <li>{@code roles}: ["ADMIN"] becomes {@code ROLE_ADMIN}</li>
 *   <li>{@code permissions}: ["product:write"] is kept as-is</li>
 * </ul>
 */
public class JwtAuthoritiesConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    public static final String ROLES_CLAIM = "roles";
    public static final String PERMISSIONS_CLAIM = "permissions";
    private static final String ROLE_PREFIX = "ROLE_";

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        for (String role : claimAsList(jwt, ROLES_CLAIM)) {
            authorities.add(new SimpleGrantedAuthority(
                    role.startsWith(ROLE_PREFIX) ? role : ROLE_PREFIX + role));
        }
        for (String permission : claimAsList(jwt, PERMISSIONS_CLAIM)) {
            authorities.add(new SimpleGrantedAuthority(permission));
        }
        return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
    }

    private static Collection<String> claimAsList(Jwt jwt, String name) {
        List<String> values = jwt.getClaimAsStringList(name);
        return values == null ? List.of() : values;
    }
}
