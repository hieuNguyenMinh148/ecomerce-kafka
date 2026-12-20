package com.company.ecommerce.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/** Settings under {@code app.security}. */
@ConfigurationProperties(prefix = "app.security")
public class AppSecurityProperties {

    private boolean enabled = true;

    /** Ant patterns open for every HTTP method (for example /api/auth/**). */
    private List<String> publicPaths = new ArrayList<>();

    /** Ant patterns open for GET only (for example /api/products/**). */
    private List<String> publicGetPaths = new ArrayList<>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public List<String> getPublicPaths() {
        return publicPaths;
    }

    public void setPublicPaths(List<String> publicPaths) {
        this.publicPaths = publicPaths;
    }

    public List<String> getPublicGetPaths() {
        return publicGetPaths;
    }

    public void setPublicGetPaths(List<String> publicGetPaths) {
        this.publicGetPaths = publicGetPaths;
    }
}
