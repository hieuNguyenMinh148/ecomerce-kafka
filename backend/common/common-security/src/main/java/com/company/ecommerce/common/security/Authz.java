package com.company.ecommerce.common.security;

/**
 * SpEL expressions for {@code @PreAuthorize}. The permission strings are the ones seeded in user-service
 * (table role_permissions) and carried in the JWT {@code permissions} claim.
 */
public final class Authz {

    private Authz() {
    }

    public static final String USER_READ = "hasAuthority('user:read')";
    public static final String USER_MANAGE = "hasAuthority('user:manage')";
    public static final String ROLE_MANAGE = "hasAuthority('role:manage')";
    public static final String CUSTOMER_READ = "hasAuthority('customer:read')";
    public static final String PRODUCT_WRITE = "hasAuthority('product:write')";
    public static final String CATEGORY_WRITE = "hasAuthority('category:write')";
    public static final String INVENTORY_READ = "hasAuthority('inventory:read')";
    public static final String INVENTORY_ADJUST = "hasAuthority('inventory:adjust')";
    public static final String ORDER_READ_ANY = "hasAuthority('order:read:any')";
    public static final String ORDER_UPDATE = "hasAuthority('order:update')";
    public static final String ORDER_CANCEL_ANY = "hasAuthority('order:cancel:any')";
    public static final String PAYMENT_READ = "hasAuthority('payment:read')";
    public static final String PAYMENT_REFUND = "hasAuthority('payment:refund')";
    public static final String SHIPPING_READ = "hasAuthority('shipping:read')";
    public static final String SHIPPING_UPDATE = "hasAuthority('shipping:update')";
    public static final String AUDIT_READ = "hasAuthority('audit:read')";
    public static final String SYSTEM_CONFIG = "hasAuthority('system:config')";
}
