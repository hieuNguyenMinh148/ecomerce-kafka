package com.company.ecommerce.user.service;

import com.company.ecommerce.user.config.BootstrapProperties;
import com.company.ecommerce.user.entity.Role;
import com.company.ecommerce.user.entity.User;
import com.company.ecommerce.user.repository.RoleRepository;
import com.company.ecommerce.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** Creates the first SUPER_ADMIN from configuration. Nothing is created unless both values are set. */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final BootstrapProperties properties;
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder passwordEncoder;

    public AdminBootstrap(BootstrapProperties properties,
                          UserRepository users,
                          RoleRepository roles,
                          PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.users = users;
        this.roles = roles;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!StringUtils.hasText(properties.getAdminEmail()) || !StringUtils.hasText(properties.getAdminPassword())) {
            return;
        }
        String email = AuthService.normalize(properties.getAdminEmail());
        if (users.existsByEmailIgnoreCase(email)) {
            return;
        }
        Role superAdmin = roles.findByName("SUPER_ADMIN").orElseThrow();
        User admin = new User();
        admin.setEmail(email);
        admin.setFullName("Super Admin");
        admin.setPasswordHash(passwordEncoder.encode(properties.getAdminPassword()));
        admin.getRoles().add(superAdmin);
        users.save(admin);
        log.info("Bootstrap SUPER_ADMIN created for {}", email);
    }
}
