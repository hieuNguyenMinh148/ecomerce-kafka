package com.company.ecommerce.user;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** Who holds the sensitive permissions. A change of the seed must be a deliberate change of this test too. */
class RolePermissionSeedTest {

    private static final Pattern PAIR = Pattern.compile("\\('([A-Z_]+)',\\s+'([a-z:]+)'\\)");
    private static final Pattern BLOCK = Pattern.compile(
            "CROSS JOIN \\(VALUES(.*?)AS p\\(permission\\)\\s+WHERE r\\.name = '([A-Z_]+)'", Pattern.DOTALL);

    private static Set<String> rolesWith(String permission) throws IOException {
        String sql = new ClassPathResource("db/migration/V2__seed_roles_permissions.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        Set<String> roles = new TreeSet<>();
        Matcher block = BLOCK.matcher(sql);
        while (block.find()) {
            if (block.group(1).contains("('" + permission + "')")) {
                roles.add(block.group(2));
            }
        }
        Matcher pair = PAIR.matcher(sql);
        while (pair.find()) {
            if (pair.group(2).equals(permission)) {
                roles.add(pair.group(1));
            }
        }
        return roles;
    }

    @Test
    void onlyTopRolesManageRolesAndUsers() throws IOException {
        assertThat(rolesWith("role:manage")).containsExactly("SUPER_ADMIN");
        assertThat(rolesWith("user:manage")).containsExactly("ADMIN", "SUPER_ADMIN");
    }

    @Test
    void onlyAdminsAndFinanceCanRefund() throws IOException {
        assertThat(rolesWith("payment:refund")).containsExactly("ADMIN", "FINANCE_MANAGER", "SUPER_ADMIN");
    }
}
