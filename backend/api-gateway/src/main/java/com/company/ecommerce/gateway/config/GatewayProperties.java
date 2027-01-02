package com.company.ecommerce.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "app.gateway")
public class GatewayProperties {

    /** Expected {@code iss} of access tokens; must equal app.jwt.issuer of user-service. */
    private String jwtIssuer = "http://localhost:8081";

    /** Browser origins allowed to call the API (customer and admin portals). */
    private List<String> corsAllowedOrigins = new ArrayList<>();

    public String getJwtIssuer() {
        return jwtIssuer;
    }

    public void setJwtIssuer(String jwtIssuer) {
        this.jwtIssuer = jwtIssuer;
    }

    public List<String> getCorsAllowedOrigins() {
        return corsAllowedOrigins;
    }

    public void setCorsAllowedOrigins(List<String> corsAllowedOrigins) {
        this.corsAllowedOrigins = corsAllowedOrigins;
    }
}
