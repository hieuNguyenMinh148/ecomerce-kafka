package com.company.ecommerce.notification.controller;

import com.company.ecommerce.common.security.ResourceServerSecurityAutoConfiguration;
import com.company.ecommerce.notification.service.NotificationQueryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(NotificationAdminController.class)
@Import(ResourceServerSecurityAutoConfiguration.class)
class NotificationAdminSecurityTest {

    @Autowired MockMvc mvc;
    @MockitoBean NotificationQueryService notificationQueryService;
    @MockitoBean JwtDecoder jwtDecoder;

    private static RequestPostProcessor with(String permission) {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority(permission));
    }

    @Test
    void anonymousIsUnauthorized() throws Exception {
        mvc.perform(get("/api/admin/notifications"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void historyNeedsCustomerRead() throws Exception {
        mvc.perform(get("/api/admin/notifications").with(with("order:read:any")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/notifications").with(with("customer:read")))
                .andExpect(status().isOk());
    }
}
