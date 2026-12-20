INSERT INTO roles (id, name, description) VALUES
    (gen_random_uuid(), 'SUPER_ADMIN',       'Full access including role management'),
    (gen_random_uuid(), 'ADMIN',             'Administrator without role/system configuration'),
    (gen_random_uuid(), 'PRODUCT_MANAGER',   'Manages catalog'),
    (gen_random_uuid(), 'ORDER_MANAGER',     'Manages orders and shipping'),
    (gen_random_uuid(), 'INVENTORY_MANAGER', 'Manages stock'),
    (gen_random_uuid(), 'CUSTOMER_SUPPORT',  'Customer support'),
    (gen_random_uuid(), 'FINANCE_MANAGER',   'Payments and refunds'),
    (gen_random_uuid(), 'CUSTOMER',          'Shopper');

-- SUPER_ADMIN: every permission
INSERT INTO role_permissions (role_id, permission)
SELECT r.id, p.permission
FROM roles r
CROSS JOIN (VALUES
    ('user:read'), ('user:manage'), ('role:manage'), ('customer:read'),
    ('product:write'), ('category:write'),
    ('inventory:read'), ('inventory:adjust'),
    ('order:read:any'), ('order:update'), ('order:cancel:any'),
    ('payment:read'), ('payment:refund'),
    ('shipping:read'), ('shipping:update'),
    ('audit:read'), ('system:config')
) AS p(permission)
WHERE r.name = 'SUPER_ADMIN';

-- ADMIN: everything except role management and system configuration
INSERT INTO role_permissions (role_id, permission)
SELECT r.id, p.permission
FROM roles r
CROSS JOIN (VALUES
    ('user:read'), ('user:manage'), ('customer:read'),
    ('product:write'), ('category:write'),
    ('inventory:read'), ('inventory:adjust'),
    ('order:read:any'), ('order:update'), ('order:cancel:any'),
    ('payment:read'), ('payment:refund'),
    ('shipping:read'), ('shipping:update'),
    ('audit:read')
) AS p(permission)
WHERE r.name = 'ADMIN';

INSERT INTO role_permissions (role_id, permission)
SELECT r.id, p.permission
FROM roles r
JOIN (VALUES
    ('PRODUCT_MANAGER',   'product:write'),
    ('PRODUCT_MANAGER',   'category:write'),
    ('PRODUCT_MANAGER',   'inventory:read'),
    ('ORDER_MANAGER',     'order:read:any'),
    ('ORDER_MANAGER',     'order:update'),
    ('ORDER_MANAGER',     'order:cancel:any'),
    ('ORDER_MANAGER',     'shipping:read'),
    ('ORDER_MANAGER',     'shipping:update'),
    ('ORDER_MANAGER',     'customer:read'),
    ('INVENTORY_MANAGER', 'inventory:read'),
    ('INVENTORY_MANAGER', 'inventory:adjust'),
    ('CUSTOMER_SUPPORT',  'customer:read'),
    ('CUSTOMER_SUPPORT',  'order:read:any'),
    ('CUSTOMER_SUPPORT',  'order:cancel:any'),
    ('CUSTOMER_SUPPORT',  'payment:read'),
    ('CUSTOMER_SUPPORT',  'shipping:read'),
    ('FINANCE_MANAGER',   'payment:read'),
    ('FINANCE_MANAGER',   'payment:refund'),
    ('FINANCE_MANAGER',   'order:read:any')
) AS p(role_name, permission) ON p.role_name = r.name;
